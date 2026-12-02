package com.fixit.benidorm.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.local.FixItDatabase
import com.fixit.benidorm.data.local.dao.CommentDao
import com.fixit.benidorm.data.local.dao.IncidentDao
import com.fixit.benidorm.data.local.dao.PhotoDao
import com.fixit.benidorm.data.local.dao.StatusChangeDao
import com.fixit.benidorm.data.local.dao.TechnicianDao
import com.fixit.benidorm.data.local.dao.UserDao
import com.fixit.benidorm.data.local.entity.Comment
import com.fixit.benidorm.data.local.entity.Incident
import com.fixit.benidorm.data.local.entity.Photo
import com.fixit.benidorm.data.local.entity.StatusChange
import com.fixit.benidorm.data.local.entity.User
import com.fixit.benidorm.data.local.relation.IncidentDetail
import com.fixit.benidorm.data.local.relation.IncidentWithSummary
import com.fixit.benidorm.data.model.CoordinateValidator
import com.fixit.benidorm.data.model.IncidentFilter
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.IncidentValidator
import com.fixit.benidorm.data.model.UserRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class IncidentRepository(
    private val database: FixItDatabase,
    private val incidentDao: IncidentDao,
    private val userDao: UserDao,
    private val technicianDao: TechnicianDao,
    private val photoDao: PhotoDao,
    private val commentDao: CommentDao,
    private val statusChangeDao: StatusChangeDao,

    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    fun observeVisibleIncidents(
        actingUserId: Long,
        filter: IncidentFilter = IncidentFilter()
    ): Flow<AppResult<List<IncidentWithSummary>>> = flow {
        val actor = userDao.findById(actingUserId)
        if (actor == null) {
            emit(AppResult.Failure(AppError.USER_NOT_FOUND))
            return@flow
        }

        val sourceFlow: Flow<List<IncidentWithSummary>> = when (actor.role) {
            UserRole.VECINO -> incidentDao.observeFilteredByReporter(
                reporterId = actor.userId,
                status = filter.status,
                categoryId = filter.categoryId,
                zoneId = filter.zoneId,
                priority = filter.priority,
                fromDate = filter.fromDate,
                toDate = filter.toDate
            )

            UserRole.TECNICO -> {
                val ownProfile = technicianDao.findByUserId(actor.userId)
                if (ownProfile == null) {
                    emit(AppResult.Failure(AppError.PERMISSION_DENIED))
                    return@flow
                }
                incidentDao.observeFilteredForTechnician(
                    technicianId = ownProfile.technicianId,
                    status = filter.status,
                    categoryId = filter.categoryId,
                    zoneId = filter.zoneId,
                    priority = filter.priority,
                    fromDate = filter.fromDate,
                    toDate = filter.toDate
                )
            }

            UserRole.ADMINISTRADOR -> incidentDao.observeFiltered(
                status = filter.status,
                categoryId = filter.categoryId,
                zoneId = filter.zoneId,
                priority = filter.priority,
                fromDate = filter.fromDate,
                toDate = filter.toDate
            )
        }

        emitAll(sourceFlow.map { AppResult.Success(it) })
    }

    fun observeIncidentDetail(
        actingUserId: Long,
        incidentId: Long
    ): Flow<AppResult<IncidentDetail>> = flow {
        val actor = userDao.findById(actingUserId)
        if (actor == null) {
            emit(AppResult.Failure(AppError.USER_NOT_FOUND))
            return@flow
        }
        val technicianId = if (actor.role == UserRole.TECNICO) {
            val profile = technicianDao.findByUserId(actor.userId)
            if (profile == null) {
                emit(AppResult.Failure(AppError.PERMISSION_DENIED))
                return@flow
            }
            profile.technicianId
        } else {
            null
        }

        emitAll(
            incidentDao.observeDetail(incidentId).map { detail ->
                when {
                    detail == null -> AppResult.Failure(AppError.INCIDENT_NOT_FOUND)
                    !canUserReadIncident(actor, technicianId, detail.incident) ->
                        AppResult.Failure(AppError.PERMISSION_DENIED)
                    else -> AppResult.Success(
                        detail.copy(
                            photos = detail.photos.sortedBy { it.uploadDate },
                            comments = detail.comments.sortedBy { it.comment.date },
                            statusChanges = detail.statusChanges.sortedBy { it.statusChange.date }
                        )
                    )
                }
            }
        )
    }

    suspend fun getIncidentsForExport(
        actingUserId: Long,
        filter: IncidentFilter = IncidentFilter()
    ): AppResult<List<IncidentWithSummary>> {
        val actor = userDao.findById(actingUserId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        if (actor.role != UserRole.ADMINISTRADOR) {
            return AppResult.Failure(AppError.PERMISSION_DENIED)
        }
        val list = incidentDao.getFiltered(
            status = filter.status,
            categoryId = filter.categoryId,
            zoneId = filter.zoneId,
            priority = filter.priority,
            fromDate = filter.fromDate,
            toDate = filter.toDate
        )
        return AppResult.Success(list)
    }

    suspend fun createIncident(
        reporterId: Long,
        title: String,
        description: String,
        categoryId: Long?,
        zoneId: Long?,
        priority: IncidentPriority,
        photoPath: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        requireCoordinates: Boolean = true
    ): AppResult<Long> {
        val validationError = IncidentValidator.validateForCreation(
            title = title,
            description = description,
            categoryId = categoryId,
            zoneId = zoneId,
            latitude = latitude,
            longitude = longitude,
            requireCoordinates = requireCoordinates
        )
        if (validationError != null) {
            return AppResult.Failure(validationError)
        }
        val reporter = userDao.findById(reporterId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        if (reporter.role != UserRole.VECINO) return AppResult.Failure(AppError.PERMISSION_DENIED)

        val now = clock()
        val incident = Incident(
            title = title.trim(),
            description = description.trim(),
            creationDate = now,
            status = IncidentStatus.PENDIENTE,
            priority = priority,
            reporterId = reporterId,
            categoryId = categoryId!!,
            zoneId = zoneId!!,
            technicianId = null,
            latitude = latitude,
            longitude = longitude
        )
        return try {
            database.withTransaction {
                val incidentId = incidentDao.insert(incident)
                if (!photoPath.isNullOrBlank()) {
                    photoDao.insert(Photo(imagePath = photoPath, uploadDate = now, incidentId = incidentId))
                }
                AppResult.Success(incidentId)
            }
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.INVALID_CATEGORY_OR_ZONE)
        }
    }

    suspend fun updateIncident(
        actingUserId: Long,
        incidentId: Long,
        title: String,
        description: String,
        categoryId: Long?,
        zoneId: Long?,
        priority: IncidentPriority
    ): AppResult<Unit> {
        if (title.isBlank() || description.isBlank() || categoryId == null || zoneId == null) {
            return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        }
        if (!IncidentValidator.isValidTitle(title)) {
            return AppResult.Failure(AppError.INVALID_TITLE_LENGTH)
        }
        if (!IncidentValidator.isValidDescription(description)) {
            return AppResult.Failure(AppError.INVALID_DESCRIPTION_LENGTH)
        }
        if (categoryId <= 0L || zoneId <= 0L) {
            return AppResult.Failure(AppError.INVALID_CATEGORY_OR_ZONE)
        }
        val actor = userDao.findById(actingUserId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        if (actor.role != UserRole.VECINO) return AppResult.Failure(AppError.PERMISSION_DENIED)

        val incident = incidentDao.findById(incidentId) ?: return AppResult.Failure(AppError.INCIDENT_NOT_FOUND)
        if (incident.reporterId != actor.userId) return AppResult.Failure(AppError.NOT_INCIDENT_OWNER)
        if (incident.status != IncidentStatus.PENDIENTE) return AppResult.Failure(AppError.INCIDENT_NOT_EDITABLE)

        return try {
            incidentDao.update(
                incident.copy(
                    title = title.trim(),
                    description = description.trim(),
                    categoryId = categoryId,
                    zoneId = zoneId,
                    priority = priority
                )
            )
            AppResult.Success(Unit)
        } catch (exception: SQLiteConstraintException) {
            AppResult.Failure(AppError.INVALID_CATEGORY_OR_ZONE)
        }
    }

    suspend fun cancelIncident(actingUserId: Long, incidentId: Long, reason: String): AppResult<Unit> {
        if (reason.isBlank()) return AppResult.Failure(AppError.REASON_REQUIRED)
        val actor = userDao.findById(actingUserId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        if (actor.role != UserRole.VECINO) return AppResult.Failure(AppError.PERMISSION_DENIED)

        val incident = incidentDao.findById(incidentId) ?: return AppResult.Failure(AppError.INCIDENT_NOT_FOUND)
        if (incident.reporterId != actor.userId) return AppResult.Failure(AppError.NOT_INCIDENT_OWNER)
        if (incident.status != IncidentStatus.PENDIENTE) return AppResult.Failure(AppError.INCIDENT_NOT_EDITABLE)

        return applyStatusChange(incident, IncidentStatus.RECHAZADA, reason, actor.userId, incident.technicianId)
    }

    suspend fun changeStatus(
        actingUserId: Long,
        incidentId: Long,
        newStatus: IncidentStatus,
        reason: String,
        technicianIdToAssign: Long? = null
    ): AppResult<Unit> {
        if (reason.isBlank()) return AppResult.Failure(AppError.REASON_REQUIRED)
        val actor = userDao.findById(actingUserId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        val incident = incidentDao.findById(incidentId) ?: return AppResult.Failure(AppError.INCIDENT_NOT_FOUND)
        if (!incident.status.canTransitionTo(newStatus)) {
            return AppResult.Failure(AppError.INVALID_STATUS_TRANSITION)
        }

        val technicianId: Long? = when (actor.role) {
            UserRole.VECINO -> return AppResult.Failure(AppError.PERMISSION_DENIED)

            UserRole.TECNICO -> {
                val ownProfile = technicianDao.findByUserId(actor.userId)
                    ?: return AppResult.Failure(AppError.PERMISSION_DENIED)
                if (!canTechnicianModify(incident, ownProfile.technicianId)) {
                    return AppResult.Failure(AppError.PERMISSION_DENIED)
                }
                if (newStatus == IncidentStatus.ASIGNADA) {
                    if (technicianIdToAssign != null && technicianIdToAssign != ownProfile.technicianId) {
                        return AppResult.Failure(AppError.PERMISSION_DENIED)
                    }
                    if (!ownProfile.available) return AppResult.Failure(AppError.TECHNICIAN_NOT_AVAILABLE)
                    ownProfile.technicianId
                } else {
                    incident.technicianId
                }
            }

            UserRole.ADMINISTRADOR -> {
                if (newStatus == IncidentStatus.ASIGNADA) {
                    val targetId = technicianIdToAssign
                        ?: return AppResult.Failure(AppError.TECHNICIAN_REQUIRED)
                    val target = technicianDao.findById(targetId)
                        ?: return AppResult.Failure(AppError.TECHNICIAN_NOT_FOUND)
                    if (!target.available) return AppResult.Failure(AppError.TECHNICIAN_NOT_AVAILABLE)
                    target.technicianId
                } else {
                    incident.technicianId
                }
            }
        }

        return applyStatusChange(incident, newStatus, reason, actor.userId, technicianId)
    }

    suspend fun addComment(actingUserId: Long, incidentId: Long, text: String): AppResult<Long> {
        if (text.isBlank()) return AppResult.Failure(AppError.REQUIRED_FIELDS_MISSING)
        val actor = userDao.findById(actingUserId) ?: return AppResult.Failure(AppError.USER_NOT_FOUND)
        val incident = incidentDao.findById(incidentId) ?: return AppResult.Failure(AppError.INCIDENT_NOT_FOUND)

        val isAllowed = when (actor.role) {
            UserRole.VECINO -> incident.reporterId == actor.userId
            UserRole.TECNICO -> technicianDao.findByUserId(actor.userId)
                ?.let { canTechnicianModify(incident, it.technicianId) } ?: false
            UserRole.ADMINISTRADOR -> false
        }
        if (!isAllowed) return AppResult.Failure(AppError.PERMISSION_DENIED)

        val commentId = commentDao.insert(
            Comment(text = text.trim(), date = clock(), incidentId = incidentId, authorId = actor.userId)
        )
        return AppResult.Success(commentId)
    }

    private fun canUserReadIncident(actor: User, technicianId: Long?, incident: Incident): Boolean =
        when (actor.role) {
            UserRole.VECINO -> incident.reporterId == actor.userId
            UserRole.TECNICO -> technicianId != null && canTechnicianModify(incident, technicianId)
            UserRole.ADMINISTRADOR -> true
        }

    private fun canTechnicianModify(incident: Incident, technicianId: Long): Boolean =
        incident.technicianId == technicianId ||
            (incident.technicianId == null && incident.status in REVIEWABLE_STATUSES)

    private suspend fun applyStatusChange(
        incident: Incident,
        newStatus: IncidentStatus,
        reason: String,
        actingUserId: Long,
        technicianId: Long?
    ): AppResult<Unit> {
        val now = clock()
        val updatedIncident = incident.copy(
            status = newStatus,
            technicianId = technicianId,
            resolutionDate = if (newStatus == IncidentStatus.RESUELTA) now else incident.resolutionDate
        )
        database.withTransaction {
            incidentDao.update(updatedIncident)
            statusChangeDao.insert(
                StatusChange(
                    previousStatus = incident.status,
                    newStatus = newStatus,
                    date = now,
                    reason = reason.trim(),
                    incidentId = incident.incidentId,
                    userId = actingUserId
                )
            )
        }
        return AppResult.Success(Unit)
    }

    private companion object {
        val REVIEWABLE_STATUSES = setOf(IncidentStatus.PENDIENTE, IncidentStatus.EN_REVISION)
    }
}
