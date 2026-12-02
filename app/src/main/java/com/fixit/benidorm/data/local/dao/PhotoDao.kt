package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.fixit.benidorm.data.local.entity.Photo

@Dao
interface PhotoDao {
    @Insert
    suspend fun insert(photo: Photo): Long

    @Query("SELECT * FROM foto WHERE idIncidencia = :incidentId ORDER BY fechaSubida ASC")
    suspend fun findByIncidentId(incidentId: Long): List<Photo>

    @Query("SELECT rutaImagen FROM foto")
    suspend fun getAllSavedImagePaths(): List<String>
}
