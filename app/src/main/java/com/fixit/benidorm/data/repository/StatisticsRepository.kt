package com.fixit.benidorm.data.repository

import com.fixit.benidorm.data.local.dao.StatisticsDao
import com.fixit.benidorm.data.model.IncidentStatistics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class StatisticsRepository(private val statisticsDao: StatisticsDao) {
    fun observeStatistics(): Flow<IncidentStatistics> = combine(
        statisticsDao.observeTotal(),
        statisticsDao.observeCountByStatus(),
        statisticsDao.observeCountByCategory(),
        statisticsDao.observeCountByZone(),
        statisticsDao.observeAverageResolutionMillis()
    ) { total, byStatus, byCategory, byZone, averageMillis ->
        IncidentStatistics(
            total = total,
            byStatus = byStatus,
            byCategory = byCategory,
            byZone = byZone,
            averageResolutionMillis = averageMillis?.toLong()
        )
    }
}
