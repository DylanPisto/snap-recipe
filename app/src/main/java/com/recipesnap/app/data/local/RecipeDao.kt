package com.recipesnap.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes ORDER BY updated_at_millis DESC")
    fun observeAll(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<RecipeEntity?>

    @Query("SELECT * FROM recipes WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RecipeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: RecipeEntity): Long

    @Update
    suspend fun update(entity: RecipeEntity)

    @Query("UPDATE recipes SET is_favorite = :isFavorite, updated_at_millis = :updatedAtMillis WHERE id = :id")
    suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAtMillis: Long)

    @Query("UPDATE recipes SET category = :category, updated_at_millis = :updatedAtMillis WHERE id = :id")
    suspend fun updateCategory(id: Long, category: String, updatedAtMillis: Long)

    @Query("UPDATE recipes SET category = '', updated_at_millis = :updatedAtMillis WHERE LOWER(TRIM(category)) = LOWER(TRIM(:category))")
    suspend fun clearCategory(category: String, updatedAtMillis: Long)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM recipes")
    suspend fun deleteAll()
}
