package com.fixit.benidorm.data.model

import androidx.room.ColumnInfo

data class StatusCount(
    @ColumnInfo(name = "estado") val status: IncidentStatus,
    @ColumnInfo(name = "total") val total: Int
)

data class LabelCount(
    @ColumnInfo(name = "nombre") val label: String,
    @ColumnInfo(name = "total") val total: Int
)

data class IncidentStatistics(
    val total: Int,
    val byStatus: List<StatusCount>,
    val byCategory: List<LabelCount>,
    val byZone: List<LabelCount>,

    val averageResolutionMillis: Long?
)
