package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import com.fixit.benidorm.data.local.entity.StatusChange

@Dao
interface StatusChangeDao {
    @Insert
    suspend fun insert(statusChange: StatusChange): Long

    @Insert
    suspend fun insertAll(statusChanges: List<StatusChange>)
}
