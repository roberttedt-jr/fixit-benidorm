package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tecnico",
    foreignKeys = [
        ForeignKey(
            entity = User::class,
            parentColumns = ["idUsuario"],
            childColumns = ["idUsuario"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["idUsuario"], unique = true)]
)
data class Technician(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idTecnico") val technicianId: Long = 0,
    @ColumnInfo(name = "idUsuario") val userId: Long,
    @ColumnInfo(name = "especialidad") val specialty: String,
    @ColumnInfo(name = "disponible") val available: Boolean = true
)
