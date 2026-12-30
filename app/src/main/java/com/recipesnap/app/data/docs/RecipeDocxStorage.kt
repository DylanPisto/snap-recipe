package com.recipesnap.app.data.docs

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Android storage and share helper for saving SnapRecipe Docs (.docx) directly into
 * Google Drive / Files or sharing straight to Google Docs / Word.
 */
object RecipeDocxStorage {

    fun defaultCookbookFileName(): String {
        val date = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
        return "SnapRecipe_Cookbook_$date.docx"
    }

    suspend fun writeBytesToUri(
        context: Context,
        targetUri: Uri,
        bytes: ByteArray,
    ) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(targetUri, "wt")
            ?: context.contentResolver.openOutputStream(targetUri)
            ?: throw IllegalStateException("Unable to save to the selected Google Drive or file location.")
        output.use { stream ->
            stream.write(bytes)
            stream.flush()
        }
    }

    suspend fun writeShareableExportUri(
        context: Context,
        bytes: ByteArray,
        fileName: String = defaultCookbookFileName(),
    ): Uri = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val exportsDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        exportsDir.listFiles()?.filter { it.name.endsWith(".docx") }?.forEach { it.delete() }
        val file = File(exportsDir, fileName)
        file.outputStream().use { out ->
            out.write(bytes)
            out.flush()
        }
        FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file,
        )
    }

    fun buildShareToDocsIntent(
        uri: Uri,
        recipeCount: Int,
        categoryCount: Int,
    ): Intent {
        val subject = "SnapRecipe Cookbook ($recipeCount recipes)"
        val body = "Exported $recipeCount recipes grouped into $categoryCount categories for Google Docs / Word."
        return Intent(Intent.ACTION_SEND).apply {
            type = RecipeDocxExporter.DOCX_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
