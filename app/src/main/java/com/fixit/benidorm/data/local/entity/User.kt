package com.fixit.benidorm.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.fixit.benidorm.data.model.UserRole

@Entity(
    tableName = "usuario",
    indices = [Index(value = ["email"], unique = true)]
)
data class User(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "idUsuario") val userId: Long = 0,
    @ColumnInfo(name = "nombre") val name: String,

    @ColumnInfo(name = "email") val email: String,
    @ColumnInfo(name = "contrasenaHash") val passwordHash: String,
    @ColumnInfo(name = "telefono") val phone: String? = null,
    @ColumnInfo(name = "rol") val role: UserRole,
    @ColumnInfo(name = "fechaRegistro") val registrationDate: Long = System.currentTimeMillis()
)
