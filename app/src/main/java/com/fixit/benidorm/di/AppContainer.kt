package com.fixit.benidorm.di

import android.content.Context
import com.fixit.benidorm.core.security.PasswordHasher
import com.fixit.benidorm.data.local.DatabaseSeeder
import com.fixit.benidorm.data.local.FixItDatabase
import com.fixit.benidorm.data.repository.CategoryRepository
import com.fixit.benidorm.data.repository.IncidentRepository
import com.fixit.benidorm.data.repository.StatisticsRepository
import com.fixit.benidorm.data.repository.TechnicianRepository
import com.fixit.benidorm.data.repository.UserRepository
import com.fixit.benidorm.data.repository.ZoneRepository
import com.fixit.benidorm.data.session.SessionManager
import com.fixit.benidorm.data.session.ThemePreferences
import com.fixit.benidorm.data.storage.ImageStorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val passwordHasher = PasswordHasher()

    private val databaseSeeder: DatabaseSeeder by lazy {
        DatabaseSeeder(
            databaseProvider = { database },
            passwordHasher = passwordHasher,
            scope = applicationScope
        )
    }

    val database: FixItDatabase by lazy {
        FixItDatabase.build(
            context = appContext,
            callback = databaseSeeder
        )
    }

    val themePreferences: ThemePreferences by lazy {
        ThemePreferences(appContext)
    }

    val sessionManager: SessionManager by lazy {
        SessionManager(
            context = appContext,
            userDaoProvider = { database.userDao() },
            onBeforeRestore = { databaseSeeder.migrateLegacyDemoNeighborIfNeeded(database) }
        )
    }

    val userRepository: UserRepository by lazy {
        UserRepository(
            userDao = database.userDao(),
            passwordHasher = passwordHasher,
            onBeforeLogin = { databaseSeeder.migrateLegacyDemoNeighborIfNeeded(database) }
        )
    }

    val technicianRepository: TechnicianRepository by lazy {
        TechnicianRepository(database, database.technicianDao(), database.userDao(), userRepository)
    }

    val categoryRepository: CategoryRepository by lazy {
        CategoryRepository(database.categoryDao())
    }

    val zoneRepository: ZoneRepository by lazy {
        ZoneRepository(database.zoneDao())
    }

    val incidentRepository: IncidentRepository by lazy {
        IncidentRepository(
            database = database,
            incidentDao = database.incidentDao(),
            userDao = database.userDao(),
            technicianDao = database.technicianDao(),
            photoDao = database.photoDao(),
            commentDao = database.commentDao(),
            statusChangeDao = database.statusChangeDao()
        )
    }

    val statisticsRepository: StatisticsRepository by lazy {
        StatisticsRepository(database.statisticsDao())
    }

    val imageStorageManager: ImageStorageManager by lazy {
        ImageStorageManager(appContext)
    }
}
