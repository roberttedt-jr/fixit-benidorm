package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "comentario",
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
data class Comment(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idComentario") val commentId: Long = 0,
    @ColumnInfo(name = "texto") val text: String,
    @ColumnInfo(name = "fecha") val date: Long,
    @ColumnInfo(name = "idIncidencia") val incidentId: Long,
    @ColumnInfo(name = "idUsuario") val authorId: Long
)
