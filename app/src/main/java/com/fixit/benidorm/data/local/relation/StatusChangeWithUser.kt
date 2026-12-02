package com.fixit.benidorm.data.local.relation

import androidx.room.Embedded
import androidx.room.Relation
import com.fixit.benidorm.data.local.entity.StatusChange
import com.fixit.benidorm.data.local.entity.User

data class StatusChangeWithUser(
    @Embedded val statusChange: StatusChange,
    @Relation(parentColumn = "idUsuario", entityColumn = "idUsuario")
    val user: User
)
