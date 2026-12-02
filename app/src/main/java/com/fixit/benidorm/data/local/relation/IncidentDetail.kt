package com.fixit.benidorm.data.local.relation

import androidx.room.Embedded
import androidx.room.Relation
import com.fixit.benidorm.data.local.entity.Category
import com.fixit.benidorm.data.local.entity.Comment
import com.fixit.benidorm.data.local.entity.Incident
import com.fixit.benidorm.data.local.entity.Photo
import com.fixit.benidorm.data.local.entity.StatusChange
import com.fixit.benidorm.data.local.entity.Technician
import com.fixit.benidorm.data.local.entity.User
import com.fixit.benidorm.data.local.entity.Zone

data class IncidentDetail(
    @Embedded val incident: Incident,

    @Relation(parentColumn = "idUsuario", entityColumn = "idUsuario")
    val reporter: User,

    @Relation(parentColumn = "idCategoria", entityColumn = "idCategoria")
    val category: Category,

    @Relation(parentColumn = "idZona", entityColumn = "idZona")
    val zone: Zone,

    @Relation(entity = Technician::class, parentColumn = "idTecnico", entityColumn = "idTecnico")
    val technician: TechnicianWithUser?,

    @Relation(parentColumn = "idIncidencia", entityColumn = "idIncidencia")
    val photos: List<Photo>,

    @Relation(entity = Comment::class, parentColumn = "idIncidencia", entityColumn = "idIncidencia")
    val comments: List<CommentWithAuthor>,

    @Relation(entity = StatusChange::class, parentColumn = "idIncidencia", entityColumn = "idIncidencia")
    val statusChanges: List<StatusChangeWithUser>
)
