package com.fixit.benidorm

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.core.security.PasswordHasher
import com.fixit.benidorm.data.local.DatabaseSeeder
import com.fixit.benidorm.data.local.DemoNeighborMigrationResult
import com.fixit.benidorm.data.local.FixItDatabase
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.UserRole
import com.fixit.benidorm.data.repository.CategoryRepository
import com.fixit.benidorm.data.repository.IncidentRepository
import com.fixit.benidorm.data.repository.StatisticsRepository
import com.fixit.benidorm.data.repository.UserRepository
import com.fixit.benidorm.data.repository.ZoneRepository
import com.fixit.benidorm.data.session.SessionManager
import com.fixit.benidorm.data.storage.ImageStorageError
import com.fixit.benidorm.data.storage.ImageStorageManager
import com.fixit.benidorm.data.storage.ImageStorageResult
import com.fixit.benidorm.ui.incident.CreateIncidentFormStatus
import com.fixit.benidorm.ui.incident.CreateIncidentViewModel
import com.fixit.benidorm.ui.map.MapPostSaveEvent
import com.fixit.benidorm.ui.map.MapViewModel
import com.fixit.benidorm.ui.map.SelectedMapPoint
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class FixItDatabaseInstrumentedTest {
    private lateinit var context: Context
    private lateinit var database: FixItDatabase
    private lateinit var passwordHasher: PasswordHasher
    private lateinit var seeder: DatabaseSeeder
    private lateinit var userRepository: UserRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var incidentRepository: IncidentRepository
    private lateinit var statisticsRepository: StatisticsRepository
    private lateinit var sessionManager: SessionManager
    private lateinit var imageStorageManager: ImageStorageManager

    @Before
    fun setUp() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            passwordHasher = PasswordHasher(iterations = 10_000)
            database = Room.inMemoryDatabaseBuilder(context, FixItDatabase::class.java)
                .allowMainThreadQueries()
                .build()

            seeder = DatabaseSeeder(
                databaseProvider = { database },
                passwordHasher = passwordHasher,
                scope = CoroutineScope(Dispatchers.Unconfined)
            )
            seeder.seed(database)

            userRepository = UserRepository(
                userDao = database.userDao(),
                passwordHasher = passwordHasher,
                onBeforeLogin = { seeder.migrateLegacyDemoNeighborIfNeeded(database) }
            )
            categoryRepository = CategoryRepository(database.categoryDao())
            incidentRepository = IncidentRepository(
                database = database,
                incidentDao = database.incidentDao(),
                userDao = database.userDao(),
                technicianDao = database.technicianDao(),
                photoDao = database.photoDao(),
                commentDao = database.commentDao(),
                statusChangeDao = database.statusChangeDao()
            )
            statisticsRepository = StatisticsRepository(database.statisticsDao())
            sessionManager = SessionManager(
                context = context,
                userDaoProvider = { database.userDao() },
                onBeforeRestore = { seeder.migrateLegacyDemoNeighborIfNeeded(database) }
            )
            imageStorageManager = ImageStorageManager(context)
            sessionManager.clearSession()
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            imageStorageManager.cleanupAbandonedDrafts(maxAgeMillis = 0L)
        }
        sessionManager.clearSession()
        database.close()
    }

    @Test
    fun seedData_createsUsersCategoriesZonesAndCalculatesValidStatistics() = runBlocking {
        val stats = statisticsRepository.observeStatistics().first()
        assertEquals(7, stats.total)

        val resolved = stats.byStatus.firstOrNull { it.status == IncidentStatus.RESUELTA }?.total ?: 0
        val rejected = stats.byStatus.firstOrNull { it.status == IncidentStatus.RECHAZADA }?.total ?: 0
        assertEquals(2, resolved)
        assertEquals(1, rejected)

        val expectedAvgMillis = TimeUnit.HOURS.toMillis(84)
        assertEquals(expectedAvgMillis, stats.averageResolutionMillis)

        val loginAdmin = userRepository.login(
            DatabaseSeeder.ADMIN_EMAIL,
            DatabaseSeeder.ADMIN_PASSWORD
        )
        assertTrue(loginAdmin is AppResult.Success)
    }

    @Test
    fun statistics_whenNoResolvedIncidents_returnsNullAverageResolutionMillis() = runBlocking {
        val emptyDb = Room.inMemoryDatabaseBuilder(context, FixItDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val emptyStatsRepo = StatisticsRepository(emptyDb.statisticsDao())
            val emptyStats = emptyStatsRepo.observeStatistics().first()
            assertEquals(0, emptyStats.total)
            assertNull(emptyStats.averageResolutionMillis)
        } finally {
            emptyDb.close()
        }
    }

    @Test
    fun deleteCategoryWithIncidents_returnsCategoryHasIncidentsError() = runBlocking {
        val categories = categoryRepository.observeCategories().first()
        val lighting = categories.first { it.name == "Alumbrado público" }

        val result = categoryRepository.deleteCategory(lighting.categoryId)
        assertEquals(AppResult.Failure(AppError.CATEGORY_HAS_INCIDENTS), result)
    }

    @Test
    fun technicianCannotResolvePendingIncidentDirectly() = runBlocking {
        val laura = database.userDao().findByEmail(DatabaseSeeder.TECHNICIAN_LAURA_EMAIL)!!
        val admin = database.userDao().findByEmail(DatabaseSeeder.ADMIN_EMAIL)!!
        val allIncidents = (incidentRepository.observeVisibleIncidents(admin.userId).first()
            as AppResult.Success).data
        val pendingIncident = allIncidents.first { it.incident.status == IncidentStatus.PENDIENTE }

        val result = incidentRepository.changeStatus(
            actingUserId = laura.userId,
            incidentId = pendingIncident.incident.incidentId,
            newStatus = IncidentStatus.RESUELTA,
            reason = "Intento directo no permitido"
        )
        assertEquals(AppResult.Failure(AppError.INVALID_STATUS_TRANSITION), result)
    }

    @Test
    fun registerNeighbor_alwaysCreatesNeighborRole() = runBlocking {
        val registration = userRepository.registerNeighbor(
            name = "Vecino Nuevo",
            email = "nuevo.vecino@example.com",
            password = "Password123!",
            phone = "600999888"
        )
        assertTrue(registration is AppResult.Success)
        val createdUser = (registration as AppResult.Success).data
        assertEquals(UserRole.VECINO, createdUser.role)
    }

    @Test
    fun neighborPermissions_cannotReadOrModifyOtherNeighborIncidents() = runBlocking {
        val paula = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
        val carlos = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_CARLOS_EMAIL)!!

        val paulaVisible = incidentRepository.observeVisibleIncidents(paula.userId).first()
        assertTrue(paulaVisible is AppResult.Success)
        val paulaList = (paulaVisible as AppResult.Success).data
        assertEquals(3, paulaList.size)
        assertTrue(paulaList.all { it.incident.reporterId == paula.userId })

        val carlosList = (incidentRepository.observeVisibleIncidents(carlos.userId).first()
            as AppResult.Success).data
        val carlosIncident = carlosList.first().incident

        val detailAsPaula = incidentRepository.observeIncidentDetail(
            actingUserId = paula.userId,
            incidentId = carlosIncident.incidentId
        ).first()
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), detailAsPaula)

        val updateAsPaula = incidentRepository.updateIncident(
            actingUserId = paula.userId,
            incidentId = carlosIncident.incidentId,
            title = "Intento de edición ajena",
            description = "No permitido",
            categoryId = carlosIncident.categoryId,
            zoneId = carlosIncident.zoneId,
            priority = carlosIncident.priority
        )
        assertEquals(AppResult.Failure(AppError.NOT_INCIDENT_OWNER), updateAsPaula)
    }

    @Test
    fun technicianPermissions_cannotReadOrModifyIncidentsAssignedToAnotherTechnician() = runBlocking {
        val lauraUser = database.userDao().findByEmail(DatabaseSeeder.TECHNICIAN_LAURA_EMAIL)!!
        val javierUser = database.userDao().findByEmail(DatabaseSeeder.TECHNICIAN_JAVIER_EMAIL)!!
        val javierProfile = database.technicianDao().findByUserId(javierUser.userId)!!

        val lauraVisible = incidentRepository.observeVisibleIncidents(lauraUser.userId).first()
        assertTrue(lauraVisible is AppResult.Success)
        val lauraList = (lauraVisible as AppResult.Success).data
        assertEquals(3, lauraList.size)
        assertFalse(lauraList.any { it.incident.technicianId == javierProfile.technicianId })

        val javierList = (incidentRepository.observeVisibleIncidents(javierUser.userId).first()
            as AppResult.Success).data
        val javierAssigned = javierList.first {
            it.incident.technicianId == javierProfile.technicianId &&
                it.incident.status == IncidentStatus.ASIGNADA
        }.incident

        val detailAsLaura = incidentRepository.observeIncidentDetail(
            actingUserId = lauraUser.userId,
            incidentId = javierAssigned.incidentId
        ).first()
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), detailAsLaura)

        val modifyAsLaura = incidentRepository.changeStatus(
            actingUserId = lauraUser.userId,
            incidentId = javierAssigned.incidentId,
            newStatus = IncidentStatus.EN_PROCESO,
            reason = "Intento sobre incidencia asignada a otro técnico"
        )
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), modifyAsLaura)
    }

    @Test
    fun sessionManager_verifiesUserInRoomAndClearsSessionIfUserDeleted() = runBlocking {
        val registered = (userRepository.registerNeighbor(
            name = " Elena Temporal ",
            email = "elena.temp@example.com",
            password = "Password123!",
            phone = null
        ) as AppResult.Success).data

        sessionManager.saveSession(registered)

        val prefs = context.getSharedPreferences("fixit_benidorm_session", Context.MODE_PRIVATE)
        assertEquals(setOf("user_id"), prefs.all.keys)

        val restored = sessionManager.restoreSessionFromDatabase()
        assertNotNull(restored)
        assertEquals(registered.userId, restored!!.userId)
        assertEquals(UserRole.VECINO, restored.role)

        val deleteResult = userRepository.deleteUser(registered.userId)
        assertTrue(deleteResult is AppResult.Success)

        val restoredAfterDelete = sessionManager.restoreSessionFromDatabase()
        assertNull(restoredAfterDelete)
        assertNull(sessionManager.currentSession.value)
    }

    @Test
    fun createIncident_validatesCoordinatesAndPersistsValidPair() = runBlocking {
        val paula = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
        val category = categoryRepository.observeCategories().first().first()
        val zone = database.zoneDao().observeAll().first().first()

        val onlyLat = incidentRepository.createIncident(
            reporterId = paula.userId,
            title = "Incidencia con par incompleto",
            description = "Falta longitud",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.MEDIA,
            latitude = 38.5411,
            longitude = null
        )
        assertEquals(AppResult.Failure(AppError.INVALID_COORDINATES), onlyLat)

        val zeroZero = incidentRepository.createIncident(
            reporterId = paula.userId,
            title = "Incidencia en 0,0",
            description = "No permitido",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.MEDIA,
            latitude = 0.0,
            longitude = 0.0
        )
        assertEquals(AppResult.Failure(AppError.INVALID_COORDINATES), zeroZero)

        val validResult = incidentRepository.createIncident(
            reporterId = paula.userId,
            title = "Papelera dañada en Paseo de Levante",
            description = "Soporte suelto",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.ALTA,
            latitude = 38.53845,
            longitude = -0.12195
        )
        assertTrue(validResult is AppResult.Success)
        val createdId = (validResult as AppResult.Success).data
        val stored = database.incidentDao().findById(createdId)!!
        assertEquals(38.53845, stored.latitude!!, 0.000001)
        assertEquals(-0.12195, stored.longitude!!, 0.000001)
    }

    @Test
    fun migration1To2_preservesExistingDataWithNullCoordinates() = runBlocking {
        val testDbName = "fixit_migration_test_1_2.db"
        context.deleteDatabase(testDbName)

        val v1Helper = object : SQLiteOpenHelper(context, testDbName, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `usuario` (`idUsuario` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `nombre` TEXT NOT NULL, `email` TEXT NOT NULL, `contrasenaHash` TEXT NOT NULL, `telefono` TEXT, `rol` TEXT NOT NULL, `fechaRegistro` INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_usuario_email` ON `usuario` (`email`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `categoria` (`idCategoria` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `nombre` TEXT NOT NULL, `descripcion` TEXT NOT NULL, `icono` TEXT)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categoria_nombre` ON `categoria` (`nombre`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `zona` (`idZona` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `nombre` TEXT NOT NULL, `codigoPostal` TEXT NOT NULL, `descripcion` TEXT NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_zona_nombre` ON `zona` (`nombre`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `tecnico` (`idTecnico` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `idUsuario` INTEGER NOT NULL, `especialidad` TEXT NOT NULL, `disponible` INTEGER NOT NULL, FOREIGN KEY(`idUsuario`) REFERENCES `usuario`(`idUsuario`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tecnico_idUsuario` ON `tecnico` (`idUsuario`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `incidencia` (`idIncidencia` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `titulo` TEXT NOT NULL, `descripcion` TEXT NOT NULL, `fechaCreacion` INTEGER NOT NULL, `fechaResolucion` INTEGER, `estado` TEXT NOT NULL, `prioridad` TEXT NOT NULL, `idUsuario` INTEGER NOT NULL, `idCategoria` INTEGER NOT NULL, `idZona` INTEGER NOT NULL, `idTecnico` INTEGER, FOREIGN KEY(`idUsuario`) REFERENCES `usuario`(`idUsuario`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`idCategoria`) REFERENCES `categoria`(`idCategoria`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`idZona`) REFERENCES `zona`(`idZona`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`idTecnico`) REFERENCES `tecnico`(`idTecnico`) ON UPDATE NO ACTION ON DELETE SET NULL )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_incidencia_idUsuario` ON `incidencia` (`idUsuario`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_incidencia_idCategoria` ON `incidencia` (`idCategoria`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_incidencia_idZona` ON `incidencia` (`idZona`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_incidencia_idTecnico` ON `incidencia` (`idTecnico`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_incidencia_estado` ON `incidencia` (`estado`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `foto` (`idFoto` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `rutaImagen` TEXT NOT NULL, `fechaSubida` INTEGER NOT NULL, `idIncidencia` INTEGER NOT NULL, FOREIGN KEY(`idIncidencia`) REFERENCES `incidencia`(`idIncidencia`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_foto_idIncidencia` ON `foto` (`idIncidencia`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `comentario` (`idComentario` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `texto` TEXT NOT NULL, `fecha` INTEGER NOT NULL, `idIncidencia` INTEGER NOT NULL, `idUsuario` INTEGER NOT NULL, FOREIGN KEY(`idIncidencia`) REFERENCES `incidencia`(`idIncidencia`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`idUsuario`) REFERENCES `usuario`(`idUsuario`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_comentario_idIncidencia` ON `comentario` (`idIncidencia`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_comentario_idUsuario` ON `comentario` (`idUsuario`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `cambio_estado` (`idCambio` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `estadoAnterior` TEXT NOT NULL, `estadoNuevo` TEXT NOT NULL, `fecha` INTEGER NOT NULL, `motivo` TEXT NOT NULL, `idIncidencia` INTEGER NOT NULL, `idUsuario` INTEGER NOT NULL, FOREIGN KEY(`idIncidencia`) REFERENCES `incidencia`(`idIncidencia`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`idUsuario`) REFERENCES `usuario`(`idUsuario`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cambio_estado_idIncidencia` ON `cambio_estado` (`idIncidencia`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cambio_estado_idUsuario` ON `cambio_estado` (`idUsuario`)")

                db.execSQL("INSERT INTO usuario (idUsuario, nombre, email, contrasenaHash, telefono, rol, fechaRegistro) VALUES (1, 'Ana V1', 'ana.v1@example.com', 'hash', NULL, 'VECINO', 1000)")
                db.execSQL("INSERT INTO categoria (idCategoria, nombre, descripcion, icono) VALUES (1, 'Alumbrado', 'Farolas', 'lightbulb')")
                db.execSQL("INSERT INTO zona (idZona, nombre, codigoPostal, descripcion) VALUES (1, 'Levante', '03503', 'Playa')")
                db.execSQL("INSERT INTO incidencia (idIncidencia, titulo, descripcion, fechaCreacion, fechaResolucion, estado, prioridad, idUsuario, idCategoria, idZona, idTecnico) VALUES (10, 'Incidencia V1 sin coordenadas', 'Creada antes de la versión 2', 2000, NULL, 'PENDIENTE', 'ALTA', 1, 1, 1, NULL)")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        v1Helper.writableDatabase.close()
        v1Helper.close()

        val migratedDb = Room.databaseBuilder(context, FixItDatabase::class.java, testDbName)
            .addMigrations(FixItDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        try {
            val migratedUser = migratedDb.userDao().findById(1L)
            assertNotNull(migratedUser)
            assertEquals("Ana V1", migratedUser!!.name)

            val migratedIncident = migratedDb.incidentDao().findById(10L)
            assertNotNull(migratedIncident)
            assertEquals("Incidencia V1 sin coordenadas", migratedIncident!!.title)

            assertNull(migratedIncident.latitude)
            assertNull(migratedIncident.longitude)
        } finally {
            migratedDb.close()
            context.deleteDatabase(testDbName)
        }
    }

    @Test
    fun createIncident_enforcesNeighborPermissionAndValidatesLengthsAndMandatoryCoordinates() = runBlocking {
        val paula = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
        val javier = database.userDao().findByEmail(DatabaseSeeder.TECHNICIAN_JAVIER_EMAIL)!!
        val admin = database.userDao().findByEmail(DatabaseSeeder.ADMIN_EMAIL)!!
        val category = categoryRepository.observeCategories().first().first()
        val zone = database.zoneDao().observeAll().first().first()

        val asTechnician = incidentRepository.createIncident(
            reporterId = javier.userId,
            title = "Incidencia creada por técnico",
            description = "No permitido para el rol TECNICO",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.MEDIA,
            latitude = 38.5411,
            longitude = -0.1225
        )
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), asTechnician)

        val asAdmin = incidentRepository.createIncident(
            reporterId = admin.userId,
            title = "Incidencia creada por admin",
            description = "No permitido para el rol ADMINISTRADOR",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.MEDIA,
            latitude = 38.5411,
            longitude = -0.1225
        )
        assertEquals(AppResult.Failure(AppError.PERMISSION_DENIED), asAdmin)

        val shortTitle = incidentRepository.createIncident(
            reporterId = paula.userId,
            title = "Luz",
            description = "Descripción suficientemente detallada",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.MEDIA,
            latitude = 38.5411,
            longitude = -0.1225
        )
        assertEquals(AppResult.Failure(AppError.INVALID_TITLE_LENGTH), shortTitle)

        val shortDesc = incidentRepository.createIncident(
            reporterId = paula.userId,
            title = "Farola sin luz",
            description = "Corta",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.MEDIA,
            latitude = 38.5411,
            longitude = -0.1225
        )
        assertEquals(AppResult.Failure(AppError.INVALID_DESCRIPTION_LENGTH), shortDesc)

        val missingCoords = incidentRepository.createIncident(
            reporterId = paula.userId,
            title = "Farola sin ubicación",
            description = "Descripción válida pero sin coordenadas",
            categoryId = category.categoryId,
            zoneId = zone.zoneId,
            priority = IncidentPriority.MEDIA,
            latitude = null,
            longitude = null
        )
        assertEquals(AppResult.Failure(AppError.INVALID_COORDINATES), missingCoords)
    }

    @Test
    fun createIncidentViewModel_preservesDraftOnError_preventsDuplicateSubmit_andSyncsMapMarkersAndFilters() = runBlocking {
        val paula = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
        val carlos = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_CARLOS_EMAIL)!!
        val zoneRepository = ZoneRepository(database.zoneDao())
        val category = categoryRepository.observeCategories().first().first()
        val zone = zoneRepository.observeZones().first().first()

        sessionManager.saveSession(paula)

        val viewModelStore = ViewModelStore()
        try {
            val savedStateHandle = SavedStateHandle()
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
                    modelClass.isAssignableFrom(CreateIncidentViewModel::class.java) ->
                        CreateIncidentViewModel(
                            savedStateHandle = savedStateHandle,
                            sessionManager = sessionManager,
                            incidentRepository = incidentRepository,
                            categoryRepository = categoryRepository,
                            zoneRepository = zoneRepository
                        ) as T

                    modelClass.isAssignableFrom(MapViewModel::class.java) ->
                        MapViewModel(
                            sessionManager = sessionManager,
                            incidentRepository = incidentRepository
                        ) as T

                    else -> error("Unknown ViewModel class: $modelClass")
                }
            }
            val provider = ViewModelProvider(viewModelStore, factory)
            val createVm = provider[CreateIncidentViewModel::class.java]
            val mapVm = provider[MapViewModel::class.java]

            withTimeout(5_000) {
                createVm.uiState.first { it.isSessionVerified && it.isCatalogLoaded }
                mapVm.uiState.first { it.isSessionVerified }
            }

            val initialPoint = SelectedMapPoint(38.54020, -0.12510)
            createVm.setConfirmedLocation(initialPoint.latitude, initialPoint.longitude)
            mapVm.startRelocatingDraftPoint(initialPoint)
            mapVm.selectPointOnMap(LatLng(38.54650, -0.11900))
            val restored = mapVm.cancelRelocationAndRestorePreviousPoint()
            assertEquals(initialPoint, restored)

            createVm.onTitleChanged("Mal")
            createVm.onDescriptionChanged("Descripción completa del desperfecto en la acera.")
            createVm.onCategorySelected(category.categoryId)
            createVm.onZoneSelected(zone.zoneId)
            createVm.onPrioritySelected(IncidentPriority.ALTA)
            createVm.submitIncident()

            val errorState = withTimeout(5_000) {
                createVm.uiState.first { it.status == CreateIncidentFormStatus.ERROR }
            }
            assertEquals(CreateIncidentFormStatus.ERROR, errorState.status)
            assertEquals(AppError.INVALID_TITLE_LENGTH, errorState.titleError)
            assertEquals("Mal", errorState.title)
            assertEquals("Descripción completa del desperfecto en la acera.", errorState.description)
            assertEquals(category.categoryId, errorState.selectedCategoryId)
            assertEquals(zone.zoneId, errorState.selectedZoneId)
            assertEquals(IncidentPriority.ALTA, errorState.selectedPriority)
            assertEquals(38.54020, errorState.latitude!!, 0.00001)
            assertEquals(-0.12510, errorState.longitude!!, 0.00001)

            createVm.onTitleChanged("Arqueta hundida en el paseo de Poniente")
            val countBefore = (incidentRepository.observeVisibleIncidents(paula.userId).first()
                as AppResult.Success).data.size

            createVm.submitIncident()
            createVm.submitIncident()

            val savedState = withTimeout(5_000) {
                createVm.uiState.first { it.status == CreateIncidentFormStatus.SAVED }
            }
            assertNotNull(savedState.savedResult)
            val createdId = savedState.savedResult!!.incidentId

            val paulaIncidentsAfter = (incidentRepository.observeVisibleIncidents(paula.userId).first()
                as AppResult.Success).data
            assertEquals(countBefore + 1, paulaIncidentsAfter.size)

            assertFalse(createVm.hasUnsavedChanges())

            val mapStateWithNewIncident = withTimeout(5_000) {
                mapVm.uiState.first { state -> state.mapIncidents.any { it.incident.incidentId == createdId } }
            }
            assertEquals(1, mapStateWithNewIncident.mapIncidents.size)
            assertEquals(createdId, mapStateWithNewIncident.mapIncidents.first().incident.incidentId)

            val carlosVisible = (incidentRepository.observeVisibleIncidents(carlos.userId).first()
                as AppResult.Success).data
            assertFalse(carlosVisible.any { it.incident.incidentId == createdId })

            mapVm.setStatusFilter(IncidentStatus.RESUELTA)
            mapVm.onIncidentCreated(createdId, initialPoint.latitude, initialPoint.longitude)
            val hiddenByFilterState = withTimeout(5_000) {
                mapVm.uiState.first { it.postSaveEvent is MapPostSaveEvent.SavedHiddenByFilter }
            }
            assertNull(hiddenByFilterState.selectedPoint)
            assertEquals(IncidentStatus.RESUELTA, hiddenByFilterState.selectedStatus)
            assertTrue(hiddenByFilterState.postSaveEvent is MapPostSaveEvent.SavedHiddenByFilter)

            mapVm.clearFilterAndFocusIncident(createdId, initialPoint.toLatLng())
            val stateAfterClearFilter = withTimeout(5_000) {
                mapVm.uiState.first { it.selectedStatus == null && it.selectedSavedIncident?.incident?.incidentId == createdId }
            }
            assertEquals(createdId, stateAfterClearFilter.selectedSavedIncident!!.incident.incidentId)
        } finally {
            viewModelStore.clear()
        }
    }

    @Test
    fun demoNeighborMigration_updatesExistingAnaRowInPlacePreservingIdIncidentsCommentsAndSession() = runBlocking {
        val seededPaula = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
        val originalUserId = seededPaula.userId
        val legacyAna = seededPaula.copy(
            name = DatabaseSeeder.LEGACY_NEIGHBOR_ANA_NAME,
            email = DatabaseSeeder.LEGACY_NEIGHBOR_ANA_EMAIL
        )
        database.userDao().update(legacyAna)

        val incidentsBefore = (incidentRepository.observeVisibleIncidents(originalUserId).first()
            as AppResult.Success).data
        assertEquals(3, incidentsBefore.size)
        val targetIncidentId = incidentsBefore.first().incident.incidentId

        val commentResult = incidentRepository.addComment(
            actingUserId = originalUserId,
            incidentId = targetIncidentId,
            text = "Comentario registrado antes de actualizar la identidad demo."
        )
        assertTrue(commentResult is AppResult.Success)
        sessionManager.saveSession(legacyAna)
        assertEquals(DatabaseSeeder.LEGACY_NEIGHBOR_ANA_NAME, sessionManager.currentSession.value?.name)

        val restoredSession = sessionManager.restoreSessionFromDatabase()
        assertNotNull(restoredSession)
        assertEquals(originalUserId, restoredSession!!.userId)
        assertEquals(DatabaseSeeder.NEIGHBOR_PAULA_NAME, restoredSession.name)
        assertEquals(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL, restoredSession.email)
        assertEquals(UserRole.VECINO, restoredSession.role)

        assertNull(database.userDao().findByEmail(DatabaseSeeder.LEGACY_NEIGHBOR_ANA_EMAIL))
        val updatedUser = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
        assertEquals(originalUserId, updatedUser.userId)
        assertEquals(DatabaseSeeder.NEIGHBOR_PAULA_NAME, updatedUser.name)

        val incidentsAfter = (incidentRepository.observeVisibleIncidents(originalUserId).first()
            as AppResult.Success).data
        assertEquals(3, incidentsAfter.size)
        assertEquals(
            incidentsBefore.map { it.incident.incidentId },
            incidentsAfter.map { it.incident.incidentId }
        )

        val detailAfter = (incidentRepository.observeIncidentDetail(originalUserId, targetIncidentId).first()
            as AppResult.Success).data
        assertEquals(1, detailAfter.comments.size)
        assertEquals(DatabaseSeeder.NEIGHBOR_PAULA_NAME, detailAfter.comments.first().author.name)

        val loginPaula = userRepository.login(
            DatabaseSeeder.NEIGHBOR_PAULA_EMAIL,
            DatabaseSeeder.NEIGHBOR_PASSWORD
        )
        assertTrue(loginPaula is AppResult.Success)
        assertEquals(originalUserId, (loginPaula as AppResult.Success).data.userId)

        val loginOldEmail = userRepository.login(
            DatabaseSeeder.LEGACY_NEIGHBOR_ANA_EMAIL,
            DatabaseSeeder.NEIGHBOR_PASSWORD
        )
        assertEquals(AppResult.Failure(AppError.INVALID_CREDENTIALS), loginOldEmail)

        val secondRun = seeder.migrateLegacyDemoNeighborIfNeeded(database)
        assertEquals(DemoNeighborMigrationResult.ALREADY_UP_TO_DATE, secondRun)
    }

    @Test
    fun demoNeighborMigration_doesNotOverwriteCustomizedAccount_andHandlesEmailConflictSafely() = runBlocking {
        val seededPaula = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
        val customizedLegacyUser = seededPaula.copy(
            name = "Ana García Personalizada",
            email = DatabaseSeeder.LEGACY_NEIGHBOR_ANA_EMAIL,
            phone = "699112233"
        )
        database.userDao().update(customizedLegacyUser)

        val customizedResult = seeder.migrateLegacyDemoNeighborIfNeeded(database)
        assertEquals(DemoNeighborMigrationResult.SKIPPED_CUSTOMIZED_ACCOUNT, customizedResult)
        val preservedCustom = database.userDao().findById(seededPaula.userId)!!
        assertEquals("Ana García Personalizada", preservedCustom.name)
        assertEquals(DatabaseSeeder.LEGACY_NEIGHBOR_ANA_EMAIL, preservedCustom.email)
        assertEquals("699112233", preservedCustom.phone)

        database.userDao().update(
            seededPaula.copy(
                name = DatabaseSeeder.LEGACY_NEIGHBOR_ANA_NAME,
                email = DatabaseSeeder.LEGACY_NEIGHBOR_ANA_EMAIL,
                phone = null
            )
        )
        val manualPaulaRegistration = userRepository.registerNeighbor(
            name = "Otra Paula Registrada",
            email = DatabaseSeeder.NEIGHBOR_PAULA_EMAIL,
            password = "OtraPassword123!",
            phone = "611223344"
        )
        assertTrue(manualPaulaRegistration is AppResult.Success)
        val otherPaulaId = (manualPaulaRegistration as AppResult.Success).data.userId

        val conflictResult = seeder.migrateLegacyDemoNeighborIfNeeded(database)
        assertEquals(DemoNeighborMigrationResult.SKIPPED_EMAIL_CONFLICT, conflictResult)

        val stillLegacy = database.userDao().findById(seededPaula.userId)!!
        assertEquals(DatabaseSeeder.LEGACY_NEIGHBOR_ANA_EMAIL, stillLegacy.email)
        val otherPaula = database.userDao().findById(otherPaulaId)!!
        assertEquals("Otra Paula Registrada", otherPaula.name)
        val legacyIncidents = (incidentRepository.observeVisibleIncidents(seededPaula.userId).first()
            as AppResult.Success).data
        assertEquals(3, legacyIncidents.size)
    }

    @Test
    fun imageStorageManager_validatesHeader_downscales_andNormalizesToJpeg() = runBlocking {
        val sampleBitmap = Bitmap.createBitmap(2000, 1000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sampleBitmap)
        canvas.drawColor(Color.TRANSPARENT)
        val paint = Paint().apply { color = Color.BLUE }
        canvas.drawCircle(500f, 500f, 300f, paint)

        val pngBytes = ByteArrayOutputStream().use { out ->
            sampleBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        sampleBitmap.recycle()

        val result = imageStorageManager.importDraftPhotoFromStreams {
            ByteArrayInputStream(pngBytes)
        }

        assertTrue("La importación de imagen válida debe ser exitosa", result is ImageStorageResult.Success)
        val relativeDraftPath = (result as ImageStorageResult.Success).data
        assertTrue(relativeDraftPath.startsWith("incident_photos/drafts/"))
        assertTrue(imageStorageManager.isDraftPhotoPath(relativeDraftPath))
        assertTrue(imageStorageManager.doesRelativePhotoExist(relativeDraftPath))

        val thumbnail = imageStorageManager.loadThumbnailBitmap(relativeDraftPath, targetMaxDimensionPx = 400)
        assertNotNull("La miniatura decodificada no debe ser nula", thumbnail)
        assertTrue(thumbnail!!.width <= 400 && thumbnail.height <= 400)

        val deleted = imageStorageManager.deleteDraftPhotoIfTemp(relativeDraftPath)
        assertTrue(deleted)
        assertFalse(imageStorageManager.doesRelativePhotoExist(relativeDraftPath))
    }

    @Test
    fun imageStorageManager_rejectsCorruptedOrNonImageFile() = runBlocking {
        val corruptedBytes = "Este contenido no es una cabecera de imagen válida".toByteArray(Charsets.UTF_8)
        val result = imageStorageManager.importDraftPhotoFromStreams {
            ByteArrayInputStream(corruptedBytes)
        }

        assertTrue("Los bytes corruptos deben devolver Failure", result is ImageStorageResult.Failure)
        val error = (result as ImageStorageResult.Failure).error
        assertTrue(
            error == ImageStorageError.UNSUPPORTED_OR_CORRUPTED_IMAGE ||
                error == ImageStorageError.SOURCE_UNREADABLE
        )
    }

    @Test
    fun createIncident_withPhoto_savesPhotoRecord_andPromotesDraftToSavedFolder() {
        runBlocking {
            val paula = database.userDao().findByEmail(DatabaseSeeder.NEIGHBOR_PAULA_EMAIL)!!
            val category = database.categoryDao().observeAll().first().first()
            val zone = database.zoneDao().observeAll().first().first()

            val sampleBitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.RGB_565)
            val jpegBytes = ByteArrayOutputStream().use { out ->
                sampleBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                out.toByteArray()
            }
            sampleBitmap.recycle()

            val draftResult = imageStorageManager.importDraftPhotoFromStreams {
                ByteArrayInputStream(jpegBytes)
            }
            assertTrue(draftResult is ImageStorageResult.Success)
            val draftPath = (draftResult as ImageStorageResult.Success).data
            val promoteResult = imageStorageManager.promoteDraftToSavedPhoto(draftPath)
            assertTrue(promoteResult is ImageStorageResult.Success)
            val savedRelativePath = (promoteResult as ImageStorageResult.Success).data

            val createResult = incidentRepository.createIncident(
                reporterId = paula.userId,
                title = "Banco roto con tablón suelto",
                description = "El banco situado junto a la fuente tiene un tablón de madera astillado.",
                categoryId = category.categoryId,
                zoneId = zone.zoneId,
                priority = IncidentPriority.MEDIA,
                photoPath = savedRelativePath,
                latitude = 38.5415,
                longitude = -0.1235
            )

            assertTrue("El guardado con foto debe ser exitoso", createResult is AppResult.Success)
            val incidentId = (createResult as AppResult.Success).data

            val photos = database.photoDao().findByIncidentId(incidentId)
            assertEquals(1, photos.size)

            val savedPhotoPath = photos.first().imagePath
            assertEquals(savedRelativePath, savedPhotoPath)
            assertTrue("La ruta debe estar en incident_photos/saved/", savedPhotoPath.startsWith("incident_photos/saved/"))
            assertTrue("El archivo guardado debe existir físicamente", imageStorageManager.doesRelativePhotoExist(savedPhotoPath))

            val incidentWithSummary = database.incidentDao().observeByReporter(paula.userId).first()
                .first { it.incident.incidentId == incidentId }
            assertEquals(savedPhotoPath, incidentWithSummary.primaryPhotoPath)

            imageStorageManager.resolveRelativeFile(savedPhotoPath)?.delete()
        }
    }

    @Test
    fun discardDraft_cleansUpOnlyTemporaryDraftPhoto_andPreservesSavedPhotos() {
        runBlocking {
            val sampleBitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.RGB_565)
            val jpegBytes = ByteArrayOutputStream().use { out ->
                sampleBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                out.toByteArray()
            }
            sampleBitmap.recycle()

            val draft1Result = imageStorageManager.importDraftPhotoFromStreams { ByteArrayInputStream(jpegBytes) }
            val draft1Path = (draft1Result as ImageStorageResult.Success).data
            val promoteResult = imageStorageManager.promoteDraftToSavedPhoto(draft1Path)
            val savedPath = (promoteResult as ImageStorageResult.Success).data
            imageStorageManager.deleteDraftPhotoIfTemp(draft1Path)

            assertTrue(imageStorageManager.doesRelativePhotoExist(savedPath))

            val draft2Result = imageStorageManager.importDraftPhotoFromStreams { ByteArrayInputStream(jpegBytes) }
            val draft2Path = (draft2Result as ImageStorageResult.Success).data
            assertTrue(imageStorageManager.doesRelativePhotoExist(draft2Path))

            val draftDeleted = imageStorageManager.deleteDraftPhotoIfTemp(draft2Path)
            assertTrue(draftDeleted)
            assertFalse(imageStorageManager.doesRelativePhotoExist(draft2Path))

            val savedAttempt = imageStorageManager.deleteDraftPhotoIfTemp(savedPath)
            assertFalse("deleteDraftPhotoIfTemp jamás debe borrar archivos en saved/", savedAttempt)
            assertTrue("La foto guardada debe seguir existiendo intacta", imageStorageManager.doesRelativePhotoExist(savedPath))

            imageStorageManager.cleanupAbandonedDrafts(maxAgeMillis = 0L)
            assertTrue("cleanupAbandonedDrafts jamás debe borrar archivos en saved/", imageStorageManager.doesRelativePhotoExist(savedPath))

            imageStorageManager.resolveRelativeFile(savedPath)?.delete()
        }
    }
}
