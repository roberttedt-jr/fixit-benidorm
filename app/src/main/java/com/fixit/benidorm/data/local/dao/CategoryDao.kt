package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.fixit.benidorm.data.local.entity.Category
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: Category): Long

    @Update
    suspend fun update(category: Category)

    @Delete
    suspend fun delete(category: Category)

    @Query("SELECT * FROM categoria ORDER BY nombre COLLATE NOCASE")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categoria WHERE idCategoria = :categoryId")
    suspend fun findById(categoryId: Long): Category?

    @Query("SELECT * FROM categoria WHERE nombre = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): Category?

    @Query("SELECT COUNT(*) FROM incidencia WHERE idCategoria = :categoryId")
    suspend fun countIncidents(categoryId: Long): Int
}
