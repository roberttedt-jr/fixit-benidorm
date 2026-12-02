package com.fixit.benidorm.data.local.relation

import androidx.room.Embedded
import androidx.room.Relation
import com.fixit.benidorm.data.local.entity.Comment
import com.fixit.benidorm.data.local.entity.User

data class CommentWithAuthor(
    @Embedded val comment: Comment,
    @Relation(parentColumn = "idUsuario", entityColumn = "idUsuario")
    val author: User
)
