package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "foto",
    foreignKeys = [
        ForeignKey(
            entity = Incident::class,
            parentColumns = ["idIncidencia"],
            childColumns = ["idIncidencia"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["idIncidencia"])]
)
data class Photo(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idFoto") val photoId: Long = 0,

    @ColumnInfo(name = "rutaImagen") val imagePath: String,
    @ColumnInfo(name = "fechaSubida") val uploadDate: Long,
    @ColumnInfo(name = "idIncidencia") val incidentId: Long
)
