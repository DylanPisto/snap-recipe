package com.recipesnap.app.data.web

import android.content.Context
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.docs.RecipeDocxExporter
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.local.MeasurementPreferencesStore
import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeFilter
import com.recipesnap.app.data.scanner.DocxStructuredExtractor
import com.recipesnap.app.data.scanner.MultiRecipeDocumentParser
import com.recipesnap.app.data.scanner.OfflineRecipeParser
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class LocalServerSession(
    val hostIp: String,
    val port: Int,
    val token: String,
) {
    val url: String get() = "http://$hostIp:$port/s/$token"
}

interface LocalCookbookDataSource {
    fun getRecipes(): List<Recipe>
    fun getCustomGroups(): List<String>
    fun getGroupOrder(): List<String>
    fun getUnitSystemName(): String
    fun getAllowedPhotoDir(): File?
    suspend fun saveRecipe(recipe: Recipe): Long
    suspend fun setFavorite(id: Long, isFavorite: Boolean)
    suspend fun deleteRecipe(id: Long)
    fun ensureCategoryExists(category: String)
}

class AndroidCookbookDataSource(
    context: Context,
    private val repository: RecipeRepository,
    private val exploreGroupStore: ExploreGroupStore,
    private val measurementPrefs: MeasurementPreferencesStore,
) : LocalCookbookDataSource {
    private val appContext = context.applicationContext

    override fun getRecipes(): List<Recipe> = repository.currentRecipes
    override fun getCustomGroups(): List<String> = exploreGroupStore.state.value.customGroups
    override fun getGroupOrder(): List<String> = exploreGroupStore.state.value.groupOrder
    override fun getUnitSystemName(): String = measurementPrefs.unitSystem.value.name
    override fun getAllowedPhotoDir(): File = File(appContext.filesDir, "recipe_images")

    override suspend fun saveRecipe(recipe: Recipe): Long = repository.saveRecipe(recipe)
    override suspend fun setFavorite(id: Long, isFavorite: Boolean) = repository.setFavorite(id, isFavorite)
    override suspend fun deleteRecipe(id: Long) = repository.deleteRecipe(id)

    override fun ensureCategoryExists(category: String) {
        val clean = category.trim()
        if (clean.isEmpty()) return
        val existing = RecipeFilter.buildGroups(
            recipes = repository.currentRecipes,
            customGroups = exploreGroupStore.state.value.customGroups,
            preferredOrder = exploreGroupStore.state.value.groupOrder,
            includeUncategorized = false,
        ).map { it.name }
        if (existing.none { it.equals(clean, ignoreCase = true) }) {
            exploreGroupStore.addGroup(clean, existing)
        }
    }
}

/**
 * Pure-Kotlin local Wi-Fi HTTP server hosting the zero-account SnapRecipe Cookbook Website
 * directly from the user's phone. Protected by a fresh per-session random URL token and
 * stopped automatically when the user closes the QR sheet.
 */
class LocalCookbookServer(
    private val dataSource: LocalCookbookDataSource,
    private val htmlTemplateProvider: () -> String,
    private val preferredPort: Int = DEFAULT_PORT,
    private val bindAddress: InetAddress? = null,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    private val _session = MutableStateFlow<LocalServerSession?>(null)
    val session: StateFlow<LocalServerSession?> = _session.asStateFlow()

    private val _requestCount = MutableStateFlow(0)
    val requestCount: StateFlow<Int> = _requestCount.asStateFlow()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun start(): LocalServerSession? {
        if (running.get()) return _session.value
        val hostIp = bindAddress?.hostAddress ?: findLocalWifiIpv4() ?: return null
        val socket = runCatching {
            if (bindAddress != null) {
                ServerSocket(preferredPort, 32, bindAddress)
            } else {
                ServerSocket(preferredPort)
            }
        }.getOrElse {
            runCatching {
                if (bindAddress != null) ServerSocket(0, 32, bindAddress) else ServerSocket(0)
            }.getOrNull()
        } ?: return null

        val token = generateSessionToken()
        val liveSession = LocalServerSession(
            hostIp = hostIp,
            port = socket.localPort,
            token = token,
        )
        serverSocket = socket
        _session.value = liveSession
        _requestCount.value = 0
        running.set(true)

        executor.execute {
            while (running.get() && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                executor.execute { handleClient(client, token) }
            }
        }
        return liveSession
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        _session.value = null
    }

    private fun handleClient(socket: Socket, expectedToken: String) {
        socket.use { sock ->
            runCatching {
                sock.soTimeout = SOCKET_TIMEOUT_MS
                val input = BufferedInputStream(sock.getInputStream())
                val output = sock.getOutputStream()

                val request = parseHttpRequest(input) ?: return
                routeRequest(request, expectedToken, output)
            }
        }
    }

    private fun routeRequest(
        req: HttpRequest,
        expectedToken: String,
        output: OutputStream,
    ) {
        val path = req.path
        val query = req.queryParams

        // Main website entry: /s/<token> or /s/<token>/
        if (req.method == "GET" && (path == "/s/$expectedToken" || path == "/s/$expectedToken/")) {
            _requestCount.value = _requestCount.value + 1
            val html = htmlTemplateProvider().replace("__SNAP_TOKEN__", expectedToken)
            writeResponse(
                output = output,
                status = "200 OK",
                contentType = "text/html; charset=utf-8",
                body = html.toByteArray(Charsets.UTF_8),
            )
            return
        }

        // All API endpoints require matching session token query param
        if (query["t"] != expectedToken) {
            writeJson(output, "403 Forbidden", """{"error":"Invalid or expired session link."}""")
            return
        }

        _requestCount.value = _requestCount.value + 1

        when {
            req.method == "GET" && path == "/api/state" -> {
                val recipes = dataSource.getRecipes().map { r ->
                    val hasPhoto = r.sourceImagePath?.let { File(it).isFile } == true
                    WebRecipeDto(
                        id = r.id,
                        title = r.title,
                        description = r.description,
                        servings = r.servings,
                        prepTimeMinutes = r.prepTimeMinutes,
                        cookTimeMinutes = r.cookTimeMinutes,
                        category = r.category,
                        ingredients = r.ingredients,
                        steps = r.steps,
                        notes = r.notes,
                        isFavorite = r.isFavorite,
                        hasPhoto = hasPhoto,
                    )
                }
                val payload = WebStateDto(
                    recipes = recipes,
                    customGroups = dataSource.getCustomGroups(),
                    groupOrder = dataSource.getGroupOrder(),
                    unitSystem = dataSource.getUnitSystemName(),
                )
                writeJson(output, "200 OK", json.encodeToString(payload))
            }

            req.method == "GET" && path.startsWith("/api/photo/") -> {
                val id = path.removePrefix("/api/photo/").toLongOrNull()
                val recipe = id?.let { targetId -> dataSource.getRecipes().firstOrNull { it.id == targetId } }
                val photoFile = recipe?.sourceImagePath?.let { File(it) }
                val allowedDir = dataSource.getAllowedPhotoDir()?.canonicalPath
                if (photoFile != null &&
                    photoFile.isFile &&
                    allowedDir != null &&
                    photoFile.canonicalPath.startsWith(allowedDir)
                ) {
                    writeResponse(
                        output = output,
                        status = "200 OK",
                        contentType = "image/jpeg",
                        body = photoFile.readBytes(),
                    )
                } else {
                    writeJson(output, "404 Not Found", """{"error":"Photo not found"}""")
                }
            }

            req.method == "POST" && path == "/api/recipe" -> {
                val bodyText = req.body.toString(Charsets.UTF_8)
                val dto = runCatching { json.decodeFromString<SaveWebRecipeRequest>(bodyText) }.getOrNull()
                if (dto == null || dto.title.isBlank()) {
                    writeJson(output, "400 Bad Request", """{"error":"Recipe title is required."}""")
                    return
                }
                val existing = if (dto.id > 0L) {
                    dataSource.getRecipes().firstOrNull { it.id == dto.id }
                } else {
                    null
                }
                val parsedIngredients = dto.ingredientLines
                    .map { OfflineRecipeParser.splitIngredient(it) }
                    .filter { it.quantity.isNotBlank() || it.name.isNotBlank() }

                val now = System.currentTimeMillis()
                val recipeToSave = Recipe(
                    id = existing?.id ?: 0L,
                    title = dto.title.trim(),
                    description = dto.description.trim(),
                    servings = dto.servings.trim(),
                    prepTimeMinutes = dto.prepTimeMinutes?.takeIf { it >= 0 },
                    cookTimeMinutes = dto.cookTimeMinutes?.takeIf { it >= 0 },
                    category = dto.category.trim(),
                    ingredients = parsedIngredients,
                    steps = dto.steps.map { it.trim() }.filter { it.isNotEmpty() },
                    notes = dto.notes.trim(),
                    sourceImagePath = existing?.sourceImagePath,
                    isFavorite = existing?.isFavorite ?: false,
                    createdAtMillis = existing?.createdAtMillis ?: now,
                    updatedAtMillis = now,
                )
                val savedId = runBlocking { dataSource.saveRecipe(recipeToSave) }
                if (recipeToSave.category.isNotBlank()) {
                    dataSource.ensureCategoryExists(recipeToSave.category)
                }
                writeJson(output, "200 OK", """{"id":$savedId}""")
            }

            req.method == "POST" && path.startsWith("/api/recipe/") && path.endsWith("/favorite") -> {
                val id = path.removePrefix("/api/recipe/").removeSuffix("/favorite").toLongOrNull()
                val existing = id?.let { targetId -> dataSource.getRecipes().firstOrNull { it.id == targetId } }
                if (existing == null) {
                    writeJson(output, "404 Not Found", """{"error":"Recipe not found"}""")
                    return
                }
                runBlocking { dataSource.setFavorite(existing.id, !existing.isFavorite) }
                writeJson(output, "200 OK", """{"id":${existing.id},"isFavorite":${!existing.isFavorite}}""")
            }

            req.method == "DELETE" && path.startsWith("/api/recipe/") -> {
                val id = path.removePrefix("/api/recipe/").toLongOrNull()
                if (id == null) {
                    writeJson(output, "400 Bad Request", """{"error":"Invalid recipe ID"}""")
                    return
                }
                runBlocking { dataSource.deleteRecipe(id) }
                writeJson(output, "200 OK", """{"deleted":true}""")
            }

            req.method == "GET" && path == "/api/export/docx" -> {
                val categoryFilter = query["category"]?.trim().orEmpty()
                val recipeIdFilter = query["recipeId"]?.toLongOrNull()
                val allRecipes = dataSource.getRecipes()

                val filteredRecipes: List<Recipe>
                val docTitle: String
                val fileName: String
                val customGroupsForExport: List<String>

                when {
                    recipeIdFilter != null -> {
                        val single = allRecipes.firstOrNull { it.id == recipeIdFilter }
                        filteredRecipes = listOfNotNull(single)
                        docTitle = single?.title ?: "SnapRecipe"
                        fileName = "${sanitizeFileName(docTitle)}.docx"
                        customGroupsForExport = emptyList()
                    }
                    categoryFilter.isNotEmpty() -> {
                        filteredRecipes = RecipeFilter.filterRecipes(
                            recipes = allRecipes,
                            category = categoryFilter,
                        )
                        docTitle = "$categoryFilter Recipes"
                        fileName = "SnapRecipe_${sanitizeFileName(categoryFilter)}.docx"
                        customGroupsForExport = emptyList()
                    }
                    else -> {
                        filteredRecipes = allRecipes
                        docTitle = "SnapRecipe Cookbook"
                        fileName = "SnapRecipe_Cookbook.docx"
                        customGroupsForExport = dataSource.getCustomGroups()
                    }
                }

                val summary = RecipeDocxExporter.exportToDocx(
                    recipes = filteredRecipes,
                    customGroups = customGroupsForExport,
                    preferredOrder = dataSource.getGroupOrder(),
                    documentTitle = docTitle,
                )
                writeResponse(
                    output = output,
                    status = "200 OK",
                    contentType = RecipeDocxExporter.DOCX_MIME_TYPE,
                    body = summary.bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to """attachment; filename="$fileName"""",
                    ),
                )
            }

            req.method == "POST" && path == "/api/import/docx" -> {
                val fileName = query["name"]?.takeIf { it.isNotBlank() } ?: "Uploaded Cookbook.docx"
                val blocks = DocxStructuredExtractor.extractBlocksFromDocx(req.body)
                if (blocks.isEmpty()) {
                    writeJson(output, "400 Bad Request", """{"error":"Could not read any text from that .docx file."}""")
                    return
                }
                val batch = MultiRecipeDocumentParser.parseStructuredBlocks(
                    blocks = blocks,
                    sourceLabel = fileName,
                )
                val draftsToSave = if (batch.drafts.isNotEmpty()) {
                    batch.drafts
                } else {
                    val plain = DocxStructuredExtractor.toPlainText(blocks)
                    val single = (OfflineRecipeParser.parse(plain, null) as? com.recipesnap.app.data.gemini.ScanResult.Success)?.draft
                    listOfNotNull(single)
                }
                if (draftsToSave.isEmpty()) {
                    writeJson(output, "400 Bad Request", """{"error":"No recipes were detected in that .docx file."}""")
                    return
                }

                var importedCount = 0
                runBlocking {
                    for (draft in draftsToSave) {
                        val recipe = draft.toRecipe()
                        dataSource.saveRecipe(recipe)
                        if (recipe.category.isNotBlank()) {
                            dataSource.ensureCategoryExists(recipe.category)
                        }
                        importedCount++
                    }
                }
                writeJson(output, "200 OK", """{"importedCount":$importedCount}""")
            }

            else -> {
                writeJson(output, "404 Not Found", """{"error":"Not found"}""")
            }
        }
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private fun parseHttpRequest(input: BufferedInputStream): HttpRequest? {
        val requestLine = readAsciiLine(input) ?: return null
        val parts = requestLine.trim().split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase(Locale.ROOT)
        val rawTarget = parts[1]

        val pathPart = rawTarget.substringBefore('?')
        val queryPart = rawTarget.substringAfter('?', "")
        val queryParams = parseQueryParams(queryPart)

        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                val value = line.substring(colon + 1).trim()
                headers[key] = value
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (contentLength > MAX_BODY_BYTES) return null

        val body = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var offset = 0
            while (offset < contentLength) {
                val read = input.read(buf, offset, contentLength - offset)
                if (read <= 0) break
                offset += read
            }
            if (offset == contentLength) buf else buf.copyOf(offset)
        } else {
            ByteArray(0)
        }

        return HttpRequest(
            method = method,
            path = pathPart,
            queryParams = queryParams,
            headers = headers,
            body = body,
        )
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b < 0) {
                return if (baos.size() == 0) null else baos.toString("ISO-8859-1")
            }
            if (b == '\n'.code) {
                val bytes = baos.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.ISO_8859_1)
            }
            baos.write(b)
            prev = b
            if (baos.size() > 16_384) return null
        }
    }

    private fun parseQueryParams(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in raw.split('&')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            runCatching {
                map[URLDecoder.decode(key, "UTF-8")] = URLDecoder.decode(value, "UTF-8")
            }
        }
        return map
    }

    private fun writeJson(output: OutputStream, status: String, body: String) {
        writeResponse(
            output = output,
            status = status,
            contentType = "application/json; charset=utf-8",
            body = body.toByteArray(Charsets.UTF_8),
        )
    }

    private fun writeResponse(
        output: OutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n")
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
            append("\r\n")
        }
        output.write(header.toByteArray(Charsets.ISO_8859_1))
        output.write(body)
        output.flush()
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.trim()
            .replace(Regex("""[^a-zA-Z0-9_\- ]+"""), "")
            .replace(Regex("""\s+"""), "_")
            .take(48)
            .ifBlank { "SnapRecipe" }
    }

    @Serializable
    private data class WebRecipeDto(
        val id: Long,
        val title: String,
        val description: String,
        val servings: String,
        val prepTimeMinutes: Int?,
        val cookTimeMinutes: Int?,
        val category: String,
        val ingredients: List<Ingredient>,
        val steps: List<String>,
        val notes: String,
        val isFavorite: Boolean,
        val hasPhoto: Boolean,
    )

    @Serializable
    private data class WebStateDto(
        val recipes: List<WebRecipeDto>,
        val customGroups: List<String>,
        val groupOrder: List<String>,
        val unitSystem: String,
    )

    @Serializable
    private data class SaveWebRecipeRequest(
        val id: Long = 0L,
        val title: String = "",
        val category: String = "",
        val servings: String = "",
        val prepTimeMinutes: Int? = null,
        val cookTimeMinutes: Int? = null,
        val description: String = "",
        val ingredientLines: List<String> = emptyList(),
        val steps: List<String> = emptyList(),
        val notes: String = "",
    )

    companion object {
        const val DEFAULT_PORT = 8765
        private const val SOCKET_TIMEOUT_MS = 15_000
        private const val MAX_BODY_BYTES = 15 * 1024 * 1024
        private const val TOKEN_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
        private val random = SecureRandom()

        fun loadHtmlAsset(context: Context): String {
            return context.applicationContext.assets.open("web/cookbook.html")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        }

        fun generateSessionToken(length: Int = 6): String {
            val sb = StringBuilder(length)
            repeat(length) {
                sb.append(TOKEN_ALPHABET[random.nextInt(TOKEN_ALPHABET.length)])
            }
            return sb.toString()
        }

        fun findLocalWifiIpv4(): String? {
            return runCatching {
                val candidates = mutableListOf<Pair<Int, String>>()
                val ifaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val name = iface.name.lowercase(Locale.ROOT)
                    val priority = when {
                        name.startsWith("wlan") -> 0
                        name.startsWith("ap") || name.startsWith("swlan") -> 1
                        name.startsWith("eth") || name.startsWith("en") -> 2
                        else -> 3
                    }
                    for (addr in iface.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            addr.hostAddress?.let { ip -> candidates.add(priority to ip) }
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second
            }.getOrNull()
        }
    }
}
