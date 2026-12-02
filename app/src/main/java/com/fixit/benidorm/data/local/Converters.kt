package com.fixit.benidorm.data.local

import androidx.room.TypeConverter
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.UserRole

class Converters {
    @TypeConverter
    fun fromUserRole(value: UserRole?): String? = value?.name

    @TypeConverter
    fun toUserRole(value: String?): UserRole? = value?.let { UserRole.valueOf(it) }

    @TypeConverter
    fun fromIncidentStatus(value: IncidentStatus?): String? = value?.name

    @TypeConverter
    fun toIncidentStatus(value: String?): IncidentStatus? = value?.let { IncidentStatus.valueOf(it) }

    @TypeConverter
    fun fromIncidentPriority(value: IncidentPriority?): String? = value?.name

    @TypeConverter
    fun toIncidentPriority(value: String?): IncidentPriority? = value?.let { IncidentPriority.valueOf(it) }
}
