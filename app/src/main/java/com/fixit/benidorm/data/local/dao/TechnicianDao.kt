package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.fixit.benidorm.data.local.entity.Technician
import com.fixit.benidorm.data.local.relation.TechnicianWithUser
import kotlinx.coroutines.flow.Flow

@Dao
interface TechnicianDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(technician: Technician): Long

    @Update
    suspend fun update(technician: Technician)

    @Query("SELECT * FROM tecnico WHERE idTecnico = :technicianId")
    suspend fun findById(technicianId: Long): Technician?

    @Query("SELECT * FROM tecnico WHERE idUsuario = :userId LIMIT 1")
    suspend fun findByUserId(userId: Long): Technician?

    @Transaction
    @Query(
        """
        SELECT tecnico.* FROM tecnico
        INNER JOIN usuario ON usuario.idUsuario = tecnico.idUsuario
        ORDER BY usuario.nombre COLLATE NOCASE
        """
    )
    fun observeAllWithUser(): Flow<List<TechnicianWithUser>>

    @Transaction
    @Query(
        """
        SELECT tecnico.* FROM tecnico
        INNER JOIN usuario ON usuario.idUsuario = tecnico.idUsuario
        WHERE tecnico.disponible = 1
        ORDER BY usuario.nombre COLLATE NOCASE
        """
    )
    fun observeAvailableWithUser(): Flow<List<TechnicianWithUser>>
}
