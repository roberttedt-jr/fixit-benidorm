package com.fixit.benidorm.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.local.FixItDatabase
import com.fixit.benidorm.data.local.dao.TechnicianDao
import com.fixit.benidorm.data.local.dao.UserDao
import com.fixit.benidorm.data.local.entity.Technician
import com.fixit.benidorm.data.local.relation.TechnicianWithUser
import com.fixit.benidorm.data.model.UserRole
import kotlinx.coroutines.flow.Flow

class TechnicianRepository(
    private val database: FixItDatabase,
    private val technicianDao: TechnicianDao,
    private val userDao: UserDao,
    private val userRepository: UserRepository
) {
    fun observeTechnicians(): Flow<List<TechnicianWithUser>> = technicianDao.observeAllWithUser()

    fun observeAvailableTechnicians(): Flow<List<TechnicianWithUser>> = technicianDao.observeAvailableWithUser()

    suspend fun getTechnicianByUserId(userId: Long): Technician? = technicianDao.findByUserId(userId)

    suspend fun createTechnician(
        name: String,
        email: String,
        password: String,
        phone: String?,
        specialty: String
    ): AppResult<Technician> {
        if (specialty.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)

        val newUser = when (val prepared = userRepository.buildNewUser(name, email, password, phone, UserRole.TECNICO)) {
            is AppResult.Failure -> return prepared
            is AppResult.Success -> prepared.data
        }

        return try {
            database.withTransaction {
                val userId = userDao.insert(newUser)
                val technician = Technician(userId = userId, specialty = specialty.trim(), available = true)
                AppResult.Success(technician.copy(technicianId = technicianDao.insert(technician)))
            }
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.EMAIL_ALREADY_REGISTERED)
        }
    }

    suspend fun updateTechnician(technicianId: Long, specialty: String, available: Boolean): AppResult<Unit> {
        if (specialty.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        val technician = technicianDao.findById(technicianId)
            ?: return AppResult.Failure(AppError.TECHNICIAN_NOT_FOUND)
        technicianDao.update(technician.copy(specialty = specialty.trim(), available = available))
        return AppResult.Success(Unit)
    }
}
