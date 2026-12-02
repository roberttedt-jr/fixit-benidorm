package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentStatus

@Entity(
    tableName = "incidencia",
    foreignKeys = [
        ForeignKey(
            entity = User::class,
            parentColumns = ["idUsuario"],
            childColumns = ["idUsuario"],
            onDelete = ForeignKey.RESTRICT
        ),

        ForeignKey(
            entity = Category::class,
            parentColumns = ["idCategoria"],
            childColumns = ["idCategoria"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Zone::class,
            parentColumns = ["idZona"],
            childColumns = ["idZona"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = Technician::class,
            parentColumns = ["idTecnico"],
            childColumns = ["idTecnico"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["idUsuario"]),
        Index(value = ["idCategoria"]),
        Index(value = ["idZona"]),
        Index(value = ["idTecnico"]),
        Index(value = ["estado"])
    ]
)
data class Incident(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idIncidencia") val incidentId: Long = 0,
    @ColumnInfo(name = "titulo") val title: String,
    @ColumnInfo(name = "descripcion") val description: String,
    @ColumnInfo(name = "fechaCreacion") val creationDate: Long,
    @ColumnInfo(name = "fechaResolucion") val resolutionDate: Long? = null,
    @ColumnInfo(name = "estado") val status: IncidentStatus = IncidentStatus.PENDIENTE,
    @ColumnInfo(name = "prioridad") val priority: IncidentPriority,

    @ColumnInfo(name = "idUsuario") val reporterId: Long,
    @ColumnInfo(name = "idCategoria") val categoryId: Long,
    @ColumnInfo(name = "idZona") val zoneId: Long,
    @ColumnInfo(name = "idTecnico") val technicianId: Long? = null,

    @ColumnInfo(name = "latitud") val latitude: Double? = null,
    @ColumnInfo(name = "longitud") val longitude: Double? = null
)
