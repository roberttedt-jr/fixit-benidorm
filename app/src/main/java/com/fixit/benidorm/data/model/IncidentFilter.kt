package com.fixit.benidorm.data.model

data class IncidentFilter(
    val status: IncidentStatus? = null,
    val categoryId: Long? = null,
    val zoneId: Long? = null,
    val priority: IncidentPriority? = null,
    val fromDate: Long? = null,
    val toDate: Long? = null
)
