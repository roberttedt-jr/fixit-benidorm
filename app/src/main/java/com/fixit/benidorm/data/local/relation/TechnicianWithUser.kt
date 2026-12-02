package com.fixit.benidorm.data.local.relation

import androidx.room.Embedded
import androidx.room.Relation
import com.fixit.benidorm.data.local.entity.Technician
import com.fixit.benidorm.data.local.entity.User

data class TechnicianWithUser(
    @Embedded val technician: Technician,
    @Relation(parentColumn = "idUsuario", entityColumn = "idUsuario")
    val user: User
)
