package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fixit.benidorm.data.model.IncidentStatus

@Entity(
    tableName = "cambio_estado",
    foreignKeys = [
        ForeignKey(
            entity = Incident::class,
            parentColumns = ["idIncidencia"],
            childColumns = ["idIncidencia"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = User::class,
            parentColumns = ["idUsuario"],
            childColumns = ["idUsuario"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["idIncidencia"]), Index(value = ["idUsuario"])]
)
data class StatusChange(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idCambio") val changeId: Long = 0,
    @ColumnInfo(name = "estadoAnterior") val previousStatus: IncidentStatus,
    @ColumnInfo(name = "estadoNuevo") val newStatus: IncidentStatus,
    @ColumnInfo(name = "fecha") val date: Long,
    @ColumnInfo(name = "motivo") val reason: String,
    @ColumnInfo(name = "idIncidencia") val incidentId: Long,

    @ColumnInfo(name = "idUsuario") val userId: Long
)
