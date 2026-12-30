package com.recipesnap.app.data.backup

import com.recipesnap.app.data.model.Ingredient
import com.recipesnap.app.data.model.Recipe
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BackupRecipeItem(
    val title: String,
    val description: String = "",
    val servings: String = "",
    val prepTimeMinutes: Int? = null,
    val cookTimeMinutes: Int? = null,
    val category: String = "",
    val ingredients: List<Ingredient> = emptyList(),
    val steps: List<String> = emptyList(),
    val notes: String = "",
    val isFavorite: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    fun toRecipe(nowMillis: Long = System.currentTimeMillis()): Recipe {
        val created = if (createdAtMillis > 0L) createdAtMillis else nowMillis
        val updated = if (updatedAtMillis > 0L) updatedAtMillis else created
        return Recipe(
            id = 0L,
            title = title.trim().ifEmpty { "Untitled Recipe" },
            description = description.trim(),
            servings = servings.trim(),
            prepTimeMinutes = prepTimeMinutes,
            cookTimeMinutes = cookTimeMinutes,
            category = category.trim(),
            ingredients = ingredients,
            steps = steps,
            notes = notes.trim(),
            sourceImagePath = null,
            isFavorite = isFavorite,
            createdAtMillis = created,
            updatedAtMillis = updated,
        )
    }

    companion object {
        fun fromRecipe(recipe: Recipe): BackupRecipeItem = BackupRecipeItem(
            title = recipe.title,
            description = recipe.description,
            servings = recipe.servings,
            prepTimeMinutes = recipe.prepTimeMinutes,
            cookTimeMinutes = recipe.cookTimeMinutes,
            category = recipe.category,
            ingredients = recipe.ingredients,
            steps = recipe.steps,
            notes = recipe.notes,
            isFavorite = recipe.isFavorite,
            createdAtMillis = recipe.createdAtMillis,
            updatedAtMillis = recipe.updatedAtMillis,
        )
    }
}

@Serializable
data class RecipeBackupPayload(
    val version: Int = CURRENT_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val customGroups: List<String> = emptyList(),
    val groupOrder: List<String> = emptyList(),
    val recipes: List<BackupRecipeItem> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

/**
 * Compact, text-only GZIP-compressed JSON backup codec for SnapRecipe libraries.
 * Compresses ~10,000 full recipes (titles, ingredients, steps, notes, groups, favorites)
 * down to ~3-5 MB with fast, zero-account backup and restore.
 */
object RecipeBackupCodec {
    const val AUTO_BACKUP_FILE_NAME = "SnapRecipe_AutoBackup.snaprecipe"
    const val BACKUP_MIME_TYPE = "application/octet-stream"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    fun encodeGzip(
        recipes: List<Recipe>,
        customGroups: List<String>,
        groupOrder: List<String>,
        exportedAtMillis: Long = System.currentTimeMillis(),
    ): ByteArray {
        val payload = RecipeBackupPayload(
            version = RecipeBackupPayload.CURRENT_VERSION,
            exportedAtMillis = exportedAtMillis,
            customGroups = customGroups.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            groupOrder = groupOrder.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            recipes = recipes.map { BackupRecipeItem.fromRecipe(it) },
        )
        val rawJsonBytes = json.encodeToString(RecipeBackupPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
        return ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gzip ->
                gzip.write(rawJsonBytes)
            }
            baos.toByteArray()
        }
    }

    fun decode(bytes: ByteArray): RecipeBackupPayload {
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("Backup file is empty.")
        }
        val jsonBytes = if (isGzip(bytes)) {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { gzipIn ->
                com.recipesnap.app.data.security.SafetyGuards.readBoundedBytes(
                    input = gzipIn,
                    maxBytes = com.recipesnap.app.data.security.SafetyGuards.MAX_BACKUP_DECOMPRESSED_BYTES,
                    label = "Backup file",
                )
            }
        } else {
            if (bytes.size > com.recipesnap.app.data.security.SafetyGuards.MAX_BACKUP_DECOMPRESSED_BYTES) {
                throw IllegalArgumentException("Backup file exceeds the maximum safe size limit.")
            }
            bytes
        }
        val text = jsonBytes.toString(Charsets.UTF_8).trim()
        if (!text.startsWith("{")) {
            throw IllegalArgumentException("This doesn't look like a SnapRecipe backup file.")
        }
        return json.decodeFromString(RecipeBackupPayload.serializer(), text)
    }

    /**
     * Stable content fingerprint used during backup restore so existing recipes aren't duplicated.
     */
    fun fingerprint(recipe: Recipe): String {
        val normTitle = recipe.title.trim().lowercase(Locale.ROOT)
        val firstIngredients = recipe.ingredients
            .take(3)
            .joinToString("|") { it.displayLine().lowercase(Locale.ROOT) }
        val firstStep = recipe.steps.firstOrNull().orEmpty().trim().lowercase(Locale.ROOT).take(48)
        return "$normTitle::$firstIngredients::$firstStep"
    }

    private fun isGzip(bytes: ByteArray): Boolean {
        return bytes.size >= 2 &&
            bytes[0] == 0x1F.toByte() &&
            bytes[1] == 0x8B.toByte()
    }
}
