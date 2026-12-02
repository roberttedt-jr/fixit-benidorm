package com.fixit.benidorm.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.local.dao.CategoryDao
import com.fixit.benidorm.data.local.entity.Category
import kotlinx.coroutines.flow.Flow

class CategoryRepository(private val categoryDao: CategoryDao) {
    fun observeCategories(): Flow<List<Category>> = categoryDao.observeAll()

    suspend fun getCategory(categoryId: Long): Category? = categoryDao.findById(categoryId)

    suspend fun createCategory(name: String, description: String, icon: String?): AppResult<Long> {
        if (name.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        if (categoryDao.findByName(name.trim()) != null) {
            return AppResult.Failure(AppError.CATEGORY_NAME_DUPLICATED)
        }
        val category = Category(
            name = name.trim(),
            description = description.trim(),
            icon = icon?.trim()?.ifBlank { null }
        )
        return try {
            AppResult.Success(categoryDao.insert(category))
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.CATEGORY_NAME_DUPLICATED)
        }
    }

    suspend fun updateCategory(
        categoryId: Long,
        name: String,
        description: String,
        icon: String?
    ): AppResult<Unit> {
        if (name.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        val existing = categoryDao.findById(categoryId)
            ?: return AppResult.Failure(AppError.CATEGORY_NOT_FOUND)
        val sameName = categoryDao.findByName(name.trim())
        if (sameName != null && sameName.categoryId != categoryId) {
            return AppResult.Failure(AppError.CATEGORY_NAME_DUPLICATED)
        }
        return try {
            categoryDao.update(
                existing.copy(name = name.trim(), description = description.trim(), icon = icon?.trim()?.ifBlank { null })
            )
            AppResult.Success(Unit)
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.CATEGORY_NAME_DUPLICATED)
        }
    }

    suspend fun deleteCategory(categoryId: Long): AppResult<Unit> {
        val category = categoryDao.findById(categoryId)
            ?: return AppResult.Failure(AppError.CATEGORY_NOT_FOUND)
        if (categoryDao.countIncidents(categoryId) > 0) {
            return AppResult.Failure(AppError.CATEGORY_HAS_INCIDENTS)
        }
        return try {
            categoryDao.delete(category)
            AppResult.Success(Unit)
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.CATEGORY_HAS_INCIDENTS)
        }
    }
}
