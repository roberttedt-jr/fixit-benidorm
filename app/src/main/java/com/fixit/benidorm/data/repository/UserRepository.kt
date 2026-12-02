package com.fixit.benidorm.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.core.security.PasswordHasher
import com.fixit.benidorm.data.local.dao.UserDao
import com.fixit.benidorm.data.local.entity.User
import com.fixit.benidorm.data.model.UserRole
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class UserRepository(
    private val userDao: UserDao,
    private val passwordHasher: PasswordHasher,

    private val hashingDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onBeforeLogin: suspend () -> Unit = {}
) {
    fun observeUsers(): Flow<List<User>> = userDao.observeAll()

    suspend fun getUser(userId: Long): User? = userDao.findById(userId)

    suspend fun registerNeighbor(
        name: String,
        email: String,
        password: String,
        phone: String?
    ): AppResult<User> {
        val newUser = when (val prepared = buildNewUser(name, email, password, phone, UserRole.VECINO)) {
            is AppResult.Failure -> return prepared
            is AppResult.Success -> prepared.data
        }
        return try {
            AppResult.Success(newUser.copy(userId = userDao.insert(newUser)))
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.EMAIL_ALREADY_REGISTERED)
        }
    }

    suspend fun login(email: String, password: String): AppResult<User> {
        onBeforeLogin()
        val user = userDao.findByEmail(normalizeEmail(email))
            ?: return AppResult.Failure(AppError.INVALID_CREDENTIALS)
        val isValid = withContext(hashingDispatcher) { passwordHasher.verify(password, user.passwordHash) }
        return if (isValid) AppResult.Success(user) else AppResult.Failure(AppError.INVALID_CREDENTIALS)
    }

    suspend fun updateProfile(userId: Long, name: String, phone: String?): AppResult<User> {
        if (name.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        val user = userDao.findById(userId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        val updated = user.copy(name = name.trim(), phone = phone?.trim()?.ifBlank { null })
        userDao.update(updated)
        return AppResult.Success(updated)
    }

    suspend fun deleteUser(userId: Long): AppResult<Unit> {
        val user = userDao.findById(userId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        return try {
            userDao.delete(user)
            AppResult.Success(Unit)
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.USER_HAS_RELATED_DATA)
        }
    }

    internal suspend fun buildNewUser(
        name: String,
        email: String,
        password: String,
        phone: String?,
        role: UserRole
    ): AppResult<User> {
        val normalizedEmail = normalizeEmail(email)
        if (name.isBlank() || normalizedEmail.isBlank() || password.isBlank()) {
            return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        }
        if (userDao.findByEmail(normalizedEmail) != null) {
            return AppResult.Failure(AppError.EMAIL_ALREADY_REGISTERED)
        }
        val passwordHash = withContext(hashingDispatcher) { passwordHasher.hash(password) }
        return AppResult.Success(
            User(
                name = name.trim(),
                email = normalizedEmail,
                passwordHash = passwordHash,
                phone = phone?.trim()?.ifBlank { null },
                role = role
            )
        )
    }

    private fun normalizeEmail(email: String): String = email.trim().lowercase()
}
