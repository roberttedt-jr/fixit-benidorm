package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "zona",
    indices = [Index(value = ["nombre"], unique = true)]
)
data class Zone(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idZona") val zoneId: Long = 0,
    @ColumnInfo(name = "nombre") val name: String,
    @ColumnInfo(name = "codigoPostal") val postalCode: String,
    @ColumnInfo(name = "descripcion") val description: String
)
