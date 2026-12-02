package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.fixit.benidorm.data.model.LabelCount
import com.fixit.benidorm.data.model.StatusCount
import kotlinx.coroutines.flow.Flow

@Dao
interface StatisticsDao {
    @Query("SELECT COUNT(*) FROM incidencia")
    fun observeTotal(): Flow<Int>

    @Query("SELECT estado, COUNT(*) AS total FROM incidencia GROUP BY estado ORDER BY total DESC")
    fun observeCountByStatus(): Flow<List<StatusCount>>

    @Query(
        """
        SELECT c.nombre AS nombre, COUNT(i.idIncidencia) AS total
        FROM categoria c
        LEFT JOIN incidencia i ON i.idCategoria = c.idCategoria
        GROUP BY c.idCategoria
        ORDER BY total DESC, c.nombre COLLATE NOCASE
        """
    )
    fun observeCountByCategory(): Flow<List<LabelCount>>

    @Query(
        """
        SELECT z.nombre AS nombre, COUNT(i.idIncidencia) AS total
        FROM zona z
        LEFT JOIN incidencia i ON i.idZona = z.idZona
        GROUP BY z.idZona
        ORDER BY total DESC, z.nombre COLLATE NOCASE
        """
    )
    fun observeCountByZone(): Flow<List<LabelCount>>

    @Query(
        """
        SELECT AVG(fechaResolucion - fechaCreacion) FROM incidencia
        WHERE estado = 'RESUELTA'
          AND fechaResolucion IS NOT NULL
          AND fechaResolucion >= fechaCreacion
        """
    )
    fun observeAverageResolutionMillis(): Flow<Double?>
}
