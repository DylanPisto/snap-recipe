package com.recipesnap.app.data.qr

import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe
import com.recipesnap.app.data.model.RecipeDraft
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class QrRecipeItem(
    val t: String,
    val c: String = "",
    val i: List<List<String>> = emptyList(),
    val s: List<String> = emptyList()
)

@Serializable
data class QrDockPayload(
    val v: Int = 1,
    val d: String = "Recipe Dock",
    val p: Int = 1,
    val n: Int = 1,
    val r: List<QrRecipeItem> = emptyList()
)

data class QrDockPage(
    val pageIndex: Int,
    val totalPages: Int,
    val recipeTitles: List<String>,
    val qrPayload: String
)

sealed interface QrDecodeResult {
    data class Success(
        val dockName: String,
        val pageIndex: Int,
        val totalPages: Int,
        val drafts: List<RecipeDraft>
    ) : QrDecodeResult

    data class Invalid(
        val message: String
    ) : QrDecodeResult
}

object RecipeDockQrCodec {
    const val PREFIX = "RS1:"
    private const val DEFAULT_MAX_QR_CHARS = 650

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encodeDockPages(
        recipes: List<Recipe>,
        dockName: String = "Recipe Dock",
        maxQrChars: Int = DEFAULT_MAX_QR_CHARS
    ): List<QrDockPage> {
        if (recipes.isEmpty()) return emptyList()

        val cleanDockName = dockName.trim().ifBlank { "Recipe Dock" }.take(40)
        val items = recipes.map { it.toQrItem() }

        val chunks = mutableListOf<List<QrRecipeItem>>()
        var currentChunk = mutableListOf<QrRecipeItem>()

        for (item in items) {
            val candidate = currentChunk + item
            val testEncoded = encodeRawPayload(
                QrDockPayload(
                    v = 1,
                    d = cleanDockName,
                    p = 1,
                    n = 9,
                    r = candidate
                )
            )
            if (currentChunk.isNotEmpty() && testEncoded.length > maxQrChars) {
                chunks.add(currentChunk.toList())
                currentChunk = mutableListOf(item)
            } else {
                currentChunk.add(item)
            }
        }
        if (currentChunk.isNotEmpty()) {
            chunks.add(currentChunk.toList())
        }

        val totalPages = chunks.size
        return chunks.mapIndexed { index, chunk ->
            val pageNumber = index + 1
            val payload = encodeRawPayload(
                QrDockPayload(
                    v = 1,
                    d = cleanDockName,
                    p = pageNumber,
                    n = totalPages,
                    r = chunk
                )
            )
            QrDockPage(
                pageIndex = pageNumber,
                totalPages = totalPages,
                recipeTitles = chunk.map { it.t },
                qrPayload = payload
            )
        }
    }

    fun decode(rawQrText: String): QrDecodeResult {
        val trimmed = rawQrText.trim()
        if (!trimmed.startsWith(PREFIX)) {
            return QrDecodeResult.Invalid("This QR code is not a RecipeSnap Recipe Dock.")
        }

        val encodedBody = trimmed.removePrefix(PREFIX)
        val jsonText = runCatching {
            val compressed = Base64.getUrlDecoder().decode(encodedBody)
            gunzip(compressed)
        }.getOrElse {
            return QrDecodeResult.Invalid("Could not read this Recipe Dock QR code. Try moving closer.")
        }

        val payload = runCatching {
            json.decodeFromString(QrDockPayload.serializer(), jsonText)
        }.getOrElse {
            return QrDecodeResult.Invalid("This Recipe Dock QR code looks corrupted or unsupported.")
        }

        val drafts = payload.r.mapNotNull { item ->
            val title = item.t.trim()
            if (title.isEmpty()) {
                null
            } else {
                val category = item.c.trim()
                val ingredients = item.i.mapNotNull { pair ->
                    val qty = pair.getOrNull(0)?.trim().orEmpty()
                    val name = pair.getOrNull(1)?.trim().orEmpty()
                    if (qty.isEmpty() && name.isEmpty()) null else Ingredient(quantity = qty, name = name)
                }
                val steps = item.s.map { it.trim() }.filter { it.isNotEmpty() }
                RecipeDraft(
                    title = title,
                    category = category,
                    ingredients = ingredients,
                    steps = steps
                )
            }
        }

        if (drafts.isEmpty()) {
            return QrDecodeResult.Invalid("No recipes were found inside this QR code.")
        }

        val dockName = payload.d.trim().ifBlank { "Recipe Dock" }
        return QrDecodeResult.Success(
            dockName = dockName,
            pageIndex = payload.p.coerceAtLeast(1),
            totalPages = payload.n.coerceAtLeast(1),
            drafts = drafts
        )
    }

    private fun Recipe.toQrItem(): QrRecipeItem {
        return QrRecipeItem(
            t = title.trim(),
            c = category.trim(),
            i = ingredients.map { listOf(it.quantity.trim(), it.name.trim()) },
            s = steps.map { it.trim() }.filter { it.isNotEmpty() }
        )
    }

    private fun encodeRawPayload(payload: QrDockPayload): String {
        val rawJson = json.encodeToString(QrDockPayload.serializer(), payload)
        val compressed = gzip(rawJson)
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed)
    }

    private fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzipOut ->
            gzipOut.write(text.toByteArray(Charsets.UTF_8))
        }
        return out.toByteArray()
    }

    private fun gunzip(bytes: ByteArray): String {
        return GZIPInputStream(ByteArrayInputStream(bytes)).use { gzipIn ->
            val inflated = com.recipesnap.app.data.security.SafetyGuards.readBoundedBytes(
                input = gzipIn,
                maxBytes = com.recipesnap.app.data.security.SafetyGuards.MAX_QR_DECOMPRESSED_BYTES,
                label = "QR payload",
            )
            String(inflated, Charsets.UTF_8)
        }
    }
}
