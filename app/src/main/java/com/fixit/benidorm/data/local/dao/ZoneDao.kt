package com.fixit.benidorm.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.fixit.benidorm.data.local.entity.Zone
import kotlinx.coroutines.flow.Flow

@Dao
interface ZoneDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(zone: Zone): Long

    @Update
    suspend fun update(zone: Zone)

    @Delete
    suspend fun delete(zone: Zone)

    @Query("SELECT * FROM zona ORDER BY nombre COLLATE NOCASE")
    fun observeAll(): Flow<List<Zone>>

    @Query("SELECT * FROM zona WHERE idZona = :zoneId")
    suspend fun findById(zoneId: Long): Zone?

    @Query("SELECT * FROM zona WHERE nombre = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): Zone?

    @Query("SELECT COUNT(*) FROM incidencia WHERE idZona = :zoneId")
    suspend fun countIncidents(zoneId: Long): Int
}
