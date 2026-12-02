package com.fixit.benidorm.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.local.dao.ZoneDao
import com.fixit.benidorm.data.local.entity.Zone
import kotlinx.coroutines.flow.Flow

class ZoneRepository(private val zoneDao: ZoneDao) {
    fun observeZones(): Flow<List<Zone>> = zoneDao.observeAll()

    suspend fun getZone(zoneId: Long): Zone? = zoneDao.findById(zoneId)

    suspend fun createZone(name: String, postalCode: String, description: String): AppResult<Long> {
        if (name.isBlank() || postalCode.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        if (zoneDao.findByName(name.trim()) != null) {
            return AppResult.Failure(AppError.ZONE_NAME_DUPLICATED)
        }
        val zone = Zone(name = name.trim(), postalCode = postalCode.trim(), description = description.trim())
        return try {
            AppResult.Success(zoneDao.insert(zone))
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.ZONE_NAME_DUPLICATED)
        }
    }

    suspend fun updateZone(
        zoneId: Long,
        name: String,
        postalCode: String,
        description: String
    ): AppResult<Unit> {
        if (name.isBlank() || postalCode.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        val existing = zoneDao.findById(zoneId) ?: return AppResult.Failure(AppError.ZONE_NOT_FOUND)
        val sameName = zoneDao.findByName(name.trim())
        if (sameName != null && sameName.zoneId != zoneId) {
            return AppResult.Failure(AppError.ZONE_NAME_DUPLICATED)
        }
        return try {
            zoneDao.update(
                existing.copy(name = name.trim(), postalCode = postalCode.trim(), description = description.trim())
            )
            AppResult.Success(Unit)
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.ZONE_NAME_DUPLICATED)
        }
    }

    suspend fun deleteZone(zoneId: Long): AppResult<Unit> {
        val zone = zoneDao.findById(zoneId) ?: return AppResult.Failure(AppError.ZONE_NOT_FOUND)
        if (zoneDao.countIncidents(zoneId) > 0) {
            return AppResult.Failure(AppError.ZONE_HAS_INCIDENTS)
        }
        return try {
            zoneDao.delete(zone)
            AppResult.Success(Unit)
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.ZONE_HAS_INCIDENTS)
        }
    }
}
