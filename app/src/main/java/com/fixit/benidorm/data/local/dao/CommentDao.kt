package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import com.fixit.benidorm.data.local.entity.Comment

@Dao
interface CommentDao {
    @Insert
    suspend fun insert(comment: Comment): Long

    @Insert
    suspend fun insertAll(comments: List<Comment>)
}
