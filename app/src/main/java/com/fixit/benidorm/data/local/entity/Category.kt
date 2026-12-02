package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "categoria",
    indices = [Index(value = ["nombre"], unique = true)]
)
data class Category(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idCategoria") val categoryId: Long = 0,
    @ColumnInfo(name = "nombre") val name: String,
    @ColumnInfo(name = "descripcion") val description: String,

    @ColumnInfo(name = "icono") val icon: String? = null
)
