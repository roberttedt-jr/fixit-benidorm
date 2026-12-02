package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.fixit.benidorm.data.local.entity.Incident
import com.fixit.benidorm.data.local.relation.IncidentDetail
import com.fixit.benidorm.data.local.relation.IncidentWithSummary
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentStatus
import kotlinx.coroutines.flow.Flow

private const val FILTERED_INCIDENTS_QUERY = """
    SELECT * FROM incidencia
    WHERE (:status IS NULL OR estado = :status)
      AND (:categoryId IS NULL OR idCategoria = :categoryId)
      AND (:zoneId IS NULL OR idZona = :zoneId)
      AND (:priority IS NULL OR prioridad = :priority)
      AND (:fromDate IS NULL OR fechaCreacion >= :fromDate)
      AND (:toDate IS NULL OR fechaCreacion <= :toDate)
    ORDER BY fechaCreacion DESC
"""

private const val FILTERED_REPORTER_INCIDENTS_QUERY = """
    SELECT * FROM incidencia
    WHERE idUsuario = :reporterId
      AND (:status IS NULL OR estado = :status)
      AND (:categoryId IS NULL OR idCategoria = :categoryId)
      AND (:zoneId IS NULL OR idZona = :zoneId)
      AND (:priority IS NULL OR prioridad = :priority)
      AND (:fromDate IS NULL OR fechaCreacion >= :fromDate)
      AND (:toDate IS NULL OR fechaCreacion <= :toDate)
    ORDER BY fechaCreacion DESC
"""

private const val FILTERED_TECHNICIAN_INCIDENTS_QUERY = """
    SELECT * FROM incidencia
    WHERE (idTecnico = :technicianId OR (idTecnico IS NULL AND estado IN ('PENDIENTE', 'EN_REVISION')))
      AND (:status IS NULL OR estado = :status)
      AND (:categoryId IS NULL OR idCategoria = :categoryId)
      AND (:zoneId IS NULL OR idZona = :zoneId)
      AND (:priority IS NULL OR prioridad = :priority)
      AND (:fromDate IS NULL OR fechaCreacion >= :fromDate)
      AND (:toDate IS NULL OR fechaCreacion <= :toDate)
    ORDER BY fechaCreacion DESC
"""

@Dao
interface IncidentDao {
    @Insert
    suspend fun insert(incident: Incident): Long

    @Update
    suspend fun update(incident: Incident)

    @Query("SELECT * FROM incidencia WHERE idIncidencia = :incidentId")
    suspend fun findById(incidentId: Long): Incident?

    @Transaction
    @Query("SELECT * FROM incidencia WHERE idUsuario = :reporterId ORDER BY fechaCreacion DESC")
    fun observeByReporter(reporterId: Long): Flow<List<IncidentWithSummary>>

    @Transaction
    @Query(FILTERED_REPORTER_INCIDENTS_QUERY)
    fun observeFilteredByReporter(
        reporterId: Long,
        status: IncidentStatus?,
        categoryId: Long?,
        zoneId: Long?,
        priority: IncidentPriority?,
        fromDate: Long?,
        toDate: Long?
    ): Flow<List<IncidentWithSummary>>

    @Transaction
    @Query("SELECT * FROM incidencia WHERE idTecnico = :technicianId ORDER BY fechaCreacion DESC")
    fun observeByTechnician(technicianId: Long): Flow<List<IncidentWithSummary>>

    @Transaction
    @Query(FILTERED_TECHNICIAN_INCIDENTS_QUERY)
    fun observeFilteredForTechnician(
        technicianId: Long,
        status: IncidentStatus?,
        categoryId: Long?,
        zoneId: Long?,
        priority: IncidentPriority?,
        fromDate: Long?,
        toDate: Long?
    ): Flow<List<IncidentWithSummary>>

    @Transaction
    @Query(FILTERED_INCIDENTS_QUERY)
    fun observeFiltered(
        status: IncidentStatus?,
        categoryId: Long?,
        zoneId: Long?,
        priority: IncidentPriority?,
        fromDate: Long?,
        toDate: Long?
    ): Flow<List<IncidentWithSummary>>

    @Transaction
    @Query(FILTERED_INCIDENTS_QUERY)
    suspend fun getFiltered(
        status: IncidentStatus?,
        categoryId: Long?,
        zoneId: Long?,
        priority: IncidentPriority?,
        fromDate: Long?,
        toDate: Long?
    ): List<IncidentWithSummary>

    @Transaction
    @Query("SELECT * FROM incidencia WHERE idIncidencia = :incidentId")
    fun observeDetail(incidentId: Long): Flow<IncidentDetail?>
}
