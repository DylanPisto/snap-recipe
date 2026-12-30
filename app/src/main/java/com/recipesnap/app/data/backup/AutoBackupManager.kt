package com.recipesnap.app.data.backup

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import com.recipesnap.app.data.RecipeRepository
import com.recipesnap.app.data.local.ExploreGroupPrefs
import com.recipesnap.app.data.local.ExploreGroupStore
import com.recipesnap.app.data.model.Recipe
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AutoBackupState(
    val enabled: Boolean = false,
    val folderUri: String? = null,
    val folderLabel: String? = null,
    val isBackingUp: Boolean = false,
    val lastBackupAtMillis: Long = 0L,
    val lastBackupRecipeCount: Int = 0,
    val lastBackupSizeBytes: Long = 0L,
    val lastError: String? = null,
) {
    val isConfigured: Boolean
        get() = !folderUri.isNullOrBlank()
}

data class BackupRunResult(
    val success: Boolean,
    val recipeCount: Int = 0,
    val sizeBytes: Long = 0L,
    val errorMessage: String? = null,
)

data class BackupRestoreResult(
    val restoredCount: Int,
    val skippedDuplicates: Int,
    val totalInBackup: Int,
)

/**
 * Zero-account automatic folder backup manager.
 *
 * Watches [RecipeRepository] and [ExploreGroupStore] and writes a debounced, compressed
 * `.snaprecipe` backup into the user's chosen SAF folder (local Documents, SD card,
 * or a Drive/Dropbox/Syncthing-synced folder) whenever recipes or groups change.
 */
class AutoBackupManager(
    context: Context,
    private val repository: RecipeRepository,
    private val exploreGroupStore: ExploreGroupStore,
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val writeMutex = Mutex()

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<AutoBackupState> = _state.asStateFlow()

    private var debounceJob: Job? = null
    private var lastWrittenDigest: Int? = null
    private var observingStarted = false

    fun startObserving() {
        if (observingStarted) return
        observingStarted = true
        scope.launch {
            var initialized = false
            combine(
                repository.observeRecipes(),
                exploreGroupStore.state,
            ) { recipes, groupPrefs ->
                recipes to groupPrefs
            }.collect { (recipes, groupPrefs) ->
                val digest = computeContentDigest(recipes, groupPrefs)
                if (!initialized) {
                    initialized = true
                    // Record initial snapshot digest; only back up on launch if enabled and never backed up yet.
                    val current = _state.value
                    if (current.enabled && current.isConfigured && current.lastBackupAtMillis == 0L && recipes.isNotEmpty()) {
                        scheduleDebouncedBackup()
                    } else {
                        lastWrittenDigest = digest
                    }
                    return@collect
                }

                val current = _state.value
                if (current.enabled && current.isConfigured && digest != lastWrittenDigest) {
                    scheduleDebouncedBackup()
                }
            }
        }
    }

    suspend fun setBackupFolder(treeUri: Uri): BackupRunResult {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val label = extractFriendlyFolderLabel(treeUri)
        val uriString = treeUri.toString()
        prefs.edit()
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_FOLDER_URI, uriString)
            .putString(KEY_FOLDER_LABEL, label)
            .apply()
        _state.update {
            it.copy(
                enabled = true,
                folderUri = uriString,
                folderLabel = label,
                lastError = null,
            )
        }
        return runBackupNow(force = true)
    }

    fun setEnabled(enabled: Boolean) {
        if (enabled && !_state.value.isConfigured) return
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        _state.update { it.copy(enabled = enabled, lastError = null) }
        if (enabled) {
            scope.launch { runBackupNow(force = true) }
        } else {
            debounceJob?.cancel()
        }
    }

    fun clearBackupFolder() {
        debounceJob?.cancel()
        val oldUri = _state.value.folderUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (oldUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                appContext.contentResolver.releasePersistableUriPermission(oldUri, flags)
            }
        }
        prefs.edit()
            .putBoolean(KEY_ENABLED, false)
            .remove(KEY_FOLDER_URI)
            .remove(KEY_FOLDER_LABEL)
            .apply()
        _state.update {
            it.copy(
                enabled = false,
                folderUri = null,
                folderLabel = null,
                lastError = null,
            )
        }
    }

    suspend fun runBackupNow(force: Boolean = true): BackupRunResult = withContext(ioDispatcher) {
        val current = _state.value
        val uriStr = current.folderUri
            ?: return@withContext BackupRunResult(false, errorMessage = "Choose a backup folder first.")
        val treeUri = runCatching { Uri.parse(uriStr) }.getOrNull()
            ?: return@withContext BackupRunResult(false, errorMessage = "Backup folder link is invalid.")

        writeMutex.withLock {
            val recipes = repository.observeRecipes().first()
            val groupPrefs = exploreGroupStore.state.value
            val digest = computeContentDigest(recipes, groupPrefs)
            if (!force && digest == lastWrittenDigest) {
                return@withLock BackupRunResult(
                    success = true,
                    recipeCount = recipes.size,
                    sizeBytes = _state.value.lastBackupSizeBytes,
                )
            }

            _state.update { it.copy(isBackingUp = true, lastError = null) }
            try {
                val now = System.currentTimeMillis()
                val bytes = RecipeBackupCodec.encodeGzip(
                    recipes = recipes,
                    customGroups = groupPrefs.customGroups,
                    groupOrder = groupPrefs.groupOrder,
                    exportedAtMillis = now,
                )
                writeFileIntoTree(
                    treeUri = treeUri,
                    fileName = RecipeBackupCodec.AUTO_BACKUP_FILE_NAME,
                    mimeType = RecipeBackupCodec.BACKUP_MIME_TYPE,
                    bytes = bytes,
                )
                lastWrittenDigest = digest
                prefs.edit()
                    .putLong(KEY_LAST_BACKUP_AT, now)
                    .putInt(KEY_LAST_BACKUP_COUNT, recipes.size)
                    .putLong(KEY_LAST_BACKUP_SIZE, bytes.size.toLong())
                    .apply()
                _state.update {
                    it.copy(
                        isBackingUp = false,
                        lastBackupAtMillis = now,
                        lastBackupRecipeCount = recipes.size,
                        lastBackupSizeBytes = bytes.size.toLong(),
                        lastError = null,
                    )
                }
                BackupRunResult(
                    success = true,
                    recipeCount = recipes.size,
                    sizeBytes = bytes.size.toLong(),
                )
            } catch (t: Throwable) {
                val msg = t.localizedMessage ?: "Couldn't write backup file to that folder."
                _state.update { it.copy(isBackingUp = false, lastError = msg) }
                BackupRunResult(false, errorMessage = msg)
            }
        }
    }

    suspend fun restoreFromBackupUri(sourceUri: Uri): BackupRestoreResult = withContext(ioDispatcher) {
        val bytes = appContext.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: throw IllegalArgumentException("Couldn't read that backup file.")
        val payload = RecipeBackupCodec.decode(bytes)

        exploreGroupStore.mergeRestoredGroups(
            restoredCustomGroups = payload.customGroups,
            restoredGroupOrder = payload.groupOrder,
        )

        val existingRecipes = repository.observeRecipes().first()
        val existingFingerprints = existingRecipes
            .map { RecipeBackupCodec.fingerprint(it) }
            .toMutableSet()

        var restored = 0
        var skipped = 0
        for (item in payload.recipes) {
            val candidate = item.toRecipe()
            val fp = RecipeBackupCodec.fingerprint(candidate)
            if (existingFingerprints.add(fp)) {
                repository.saveRecipe(candidate)
                restored++
            } else {
                skipped++
            }
        }

        BackupRestoreResult(
            restoredCount = restored,
            skippedDuplicates = skipped,
            totalInBackup = payload.recipes.size,
        )
    }

    private fun scheduleDebouncedBackup() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            if (_state.value.enabled && _state.value.isConfigured) {
                runBackupNow(force = false)
            }
        }
    }

    private fun writeFileIntoTree(
        treeUri: Uri,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ) {
        val resolver = appContext.contentResolver
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val existingUri = findChildDocumentUri(treeUri, treeDocId, fileName)

        val targetUri = existingUri
            ?: DocumentsContract.createDocument(resolver, parentDocUri, mimeType, fileName)
            ?: throw IllegalStateException("Couldn't create backup file in selected folder.")

        val outStream = resolver.openOutputStream(targetUri, "wt")
            ?: resolver.openOutputStream(targetUri)
            ?: throw IllegalStateException("Couldn't open backup file for writing.")

        outStream.use { out ->
            out.write(bytes)
            out.flush()
        }
    }

    private fun findChildDocumentUri(treeUri: Uri, parentDocId: String, targetName: String): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        return runCatching {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    if (name.equals(targetName, ignoreCase = true) && idIdx >= 0) {
                        val docId = cursor.getString(idIdx)
                        if (!docId.isNullOrBlank()) {
                            return@use DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun loadInitialState(): AutoBackupState {
        return AutoBackupState(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            folderUri = prefs.getString(KEY_FOLDER_URI, null),
            folderLabel = prefs.getString(KEY_FOLDER_LABEL, null),
            lastBackupAtMillis = prefs.getLong(KEY_LAST_BACKUP_AT, 0L),
            lastBackupRecipeCount = prefs.getInt(KEY_LAST_BACKUP_COUNT, 0),
            lastBackupSizeBytes = prefs.getLong(KEY_LAST_BACKUP_SIZE, 0L),
        )
    }

    private fun computeContentDigest(recipes: List<Recipe>, groupPrefs: ExploreGroupPrefs): Int {
        var hash = groupPrefs.hashCode()
        for (r in recipes) {
            hash = 31 * hash + r.id.hashCode()
            hash = 31 * hash + r.title.hashCode()
            hash = 31 * hash + r.category.hashCode()
            hash = 31 * hash + r.isFavorite.hashCode()
            hash = 31 * hash + r.updatedAtMillis.hashCode()
            hash = 31 * hash + r.ingredients.size
            hash = 31 * hash + r.steps.size
        }
        return hash
    }

    private fun extractFriendlyFolderLabel(treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val cleaned = docId
            .substringAfter(':', missingDelimiterValue = docId)
            .trim('/')
        if (cleaned.isNotEmpty()) {
            return cleaned
        }
        return treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "Selected folder"
    }

    companion object {
        private const val PREFS_NAME = "recipesnap_auto_backup"
        private const val KEY_ENABLED = "auto_backup_enabled"
        private const val KEY_FOLDER_URI = "auto_backup_folder_uri"
        private const val KEY_FOLDER_LABEL = "auto_backup_folder_label"
        private const val KEY_LAST_BACKUP_AT = "auto_backup_last_at"
        private const val KEY_LAST_BACKUP_COUNT = "auto_backup_last_count"
        private const val KEY_LAST_BACKUP_SIZE = "auto_backup_last_size"
        const val DEFAULT_DEBOUNCE_MS = 4_000L

        fun formatByteSize(bytes: Long): String {
            return when {
                bytes <= 0L -> "0 KB"
                bytes < 1024L -> "$bytes B"
                bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
                else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            }
        }
    }
}
