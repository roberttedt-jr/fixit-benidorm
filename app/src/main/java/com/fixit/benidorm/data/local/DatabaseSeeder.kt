package com.fixit.benidorm.data.local

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fixit.benidorm.core.security.PasswordHasher
import com.fixit.benidorm.data.local.entity.Category
import com.fixit.benidorm.data.local.entity.Comment
import com.fixit.benidorm.data.local.entity.Incident
import com.fixit.benidorm.data.local.entity.StatusChange
import com.fixit.benidorm.data.local.entity.Technician
import com.fixit.benidorm.data.local.entity.User
import com.fixit.benidorm.data.local.entity.Zone
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.UserRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

enum class DemoNeighborMigrationResult {
    UPDATED,
    ALREADY_UP_TO_DATE,
    SKIPPED_CUSTOMIZED_ACCOUNT,
    SKIPPED_EMAIL_CONFLICT
}

class DatabaseSeeder(
    private val databaseProvider: () -> FixItDatabase,
    private val passwordHasher: PasswordHasher,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)

        scope.launch(Dispatchers.IO) {
            seed(databaseProvider())
        }
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        scope.launch(Dispatchers.IO) {
            migrateLegacyDemoNeighborIfNeeded(databaseProvider())
        }
    }

    suspend fun migrateLegacyDemoNeighborIfNeeded(
        database: FixItDatabase
    ): DemoNeighborMigrationResult {
        if (database.userDao().findByEmail(LEGACY_NEIGHBOR_ANA_EMAIL) == null) {
            return DemoNeighborMigrationResult.ALREADY_UP_TO_DATE
        }

        return database.withTransaction {
            val userDao = database.userDao()
            val legacyUser = userDao.findByEmail(LEGACY_NEIGHBOR_ANA_EMAIL)
                ?: return@withTransaction DemoNeighborMigrationResult.ALREADY_UP_TO_DATE

            val isUnmodifiedOriginalDemoIdentity =
                legacyUser.name == LEGACY_NEIGHBOR_ANA_NAME &&
                    legacyUser.role == UserRole.VECINO &&
                    legacyUser.phone == null &&
                    passwordHasher.verify(NEIGHBOR_PASSWORD, legacyUser.passwordHash)

            if (!isUnmodifiedOriginalDemoIdentity) {
                return@withTransaction DemoNeighborMigrationResult.SKIPPED_CUSTOMIZED_ACCOUNT
            }

            val existingWithNewEmail = userDao.findByEmail(NEIGHBOR_PAULA_EMAIL)
            if (existingWithNewEmail != null && existingWithNewEmail.userId != legacyUser.userId) {
                return@withTransaction DemoNeighborMigrationResult.SKIPPED_EMAIL_CONFLICT
            }

            userDao.update(
                legacyUser.copy(
                    name = NEIGHBOR_PAULA_NAME,
                    email = NEIGHBOR_PAULA_EMAIL
                )
            )
            DemoNeighborMigrationResult.UPDATED
        }
    }

    suspend fun seed(database: FixItDatabase) {
        val now = clock()
        fun daysAgo(days: Long): Long = now - TimeUnit.DAYS.toMillis(days)

        val adminHash = passwordHasher.hash(ADMIN_PASSWORD)
        val lauraHash = passwordHasher.hash(TECHNICIAN_PASSWORD)
        val javierHash = passwordHasher.hash(TECHNICIAN_PASSWORD)
        val paulaHash = passwordHasher.hash(NEIGHBOR_PASSWORD)
        val carlosHash = passwordHasher.hash(NEIGHBOR_PASSWORD)

        database.withTransaction {
            val userDao = database.userDao()
            val technicianDao = database.technicianDao()
            val categoryDao = database.categoryDao()
            val zoneDao = database.zoneDao()

            userDao.insert(
                User(
                    name = "Administración FixIt",
                    email = ADMIN_EMAIL,
                    passwordHash = adminHash,
                    phone = "965000000",
                    role = UserRole.ADMINISTRADOR,
                    registrationDate = daysAgo(60)
                )
            )
            val lauraUserId = userDao.insert(
                User(
                    name = "Laura Martínez",
                    email = TECHNICIAN_LAURA_EMAIL,
                    passwordHash = lauraHash,
                    phone = "600111222",
                    role = UserRole.TECNICO,
                    registrationDate = daysAgo(55)
                )
            )
            val javierUserId = userDao.insert(
                User(
                    name = "Javier Pérez",
                    email = TECHNICIAN_JAVIER_EMAIL,
                    passwordHash = javierHash,
                    phone = "600333444",
                    role = UserRole.TECNICO,
                    registrationDate = daysAgo(55)
                )
            )
            val paulaUserId = userDao.insert(
                User(
                    name = NEIGHBOR_PAULA_NAME,
                    email = NEIGHBOR_PAULA_EMAIL,
                    passwordHash = paulaHash,
                    phone = null,
                    role = UserRole.VECINO,
                    registrationDate = daysAgo(40)
                )
            )
            val carlosUserId = userDao.insert(
                User(
                    name = "Carlos Ruiz",
                    email = NEIGHBOR_CARLOS_EMAIL,
                    passwordHash = carlosHash,
                    phone = "611555666",
                    role = UserRole.VECINO,
                    registrationDate = daysAgo(30)
                )
            )

            val lauraTechnicianId = technicianDao.insert(
                Technician(userId = lauraUserId, specialty = "Alumbrado y electricidad", available = true)
            )
            val javierTechnicianId = technicianDao.insert(
                Technician(userId = javierUserId, specialty = "Vía pública y saneamiento", available = true)
            )

            val lightingId = categoryDao.insert(
                Category(name = "Alumbrado público", description = "Farolas apagadas, parpadeantes o dañadas", icon = "lightbulb")
            )
            val pavementId = categoryDao.insert(
                Category(name = "Aceras y pavimento", description = "Baldosas rotas, socavones y bordillos dañados", icon = "construction")
            )
            val containersId = categoryDao.insert(
                Category(name = "Contenedores y residuos", description = "Contenedores llenos, rotos o desplazados", icon = "delete")
            )
            val furnitureId = categoryDao.insert(
                Category(name = "Mobiliario urbano", description = "Bancos, papeleras, fuentes y señales dañadas", icon = "chair")
            )
            categoryDao.insert(
                Category(name = "Parques y jardines", description = "Zonas verdes, juegos infantiles y arbolado deteriorado", icon = "park")
            )
            val sewerId = categoryDao.insert(
                Category(name = "Alcantarillado", description = "Imbornales y alcantarillas atascadas o sin tapa", icon = "plumbing")
            )
            val cleaningId = categoryDao.insert(
                Category(name = "Limpieza viaria", description = "Suciedad acumulada, pintadas y vertidos en la vía pública", icon = "cleaning_services")
            )

            val oldTownId = zoneDao.insert(
                Zone(name = "Casco Antiguo", postalCode = "03501", description = "Centro histórico y entorno de la iglesia de San Jaime")
            )
            val aigueraId = zoneDao.insert(
                Zone(name = "Centro - L'Aigüera", postalCode = "03501", description = "Parque de l'Aigüera y calles del centro")
            )
            val levanteId = zoneDao.insert(
                Zone(name = "Levante", postalCode = "03503", description = "Playa de Levante y avenida del Mediterráneo")
            )
            val rinconId = zoneDao.insert(
                Zone(name = "Rincón de Loix", postalCode = "03503", description = "Zona turística al este de la playa de Levante")
            )
            val ponienteId = zoneDao.insert(
                Zone(name = "Poniente", postalCode = "03502", description = "Playa y paseo de Poniente")
            )

            insertIncident(
                database,
                Incident(
                    title = "Farola apagada en la avenida del Mediterráneo",
                    description = "La farola situada frente al número 45 lleva dos noches sin encenderse y la zona queda muy oscura.",
                    creationDate = daysAgo(1),
                    status = IncidentStatus.PENDIENTE,
                    priority = IncidentPriority.ALTA,
                    reporterId = paulaUserId,
                    categoryId = lightingId,
                    zoneId = levanteId
                ),
                emptyList()
            )

            val pavementIncidentId = insertIncident(
                database,
                Incident(
                    title = "Baldosas levantadas en la calle Santo Domingo",
                    description = "Hay varias baldosas sueltas junto al paso de peatones, con riesgo de caídas.",
                    creationDate = daysAgo(4),
                    status = IncidentStatus.EN_REVISION,
                    priority = IncidentPriority.MEDIA,
                    reporterId = carlosUserId,
                    categoryId = pavementId,
                    zoneId = oldTownId
                ),
                listOf(
                    SeedStatusChange(IncidentStatus.PENDIENTE, IncidentStatus.EN_REVISION, daysAgo(3), "Se revisará el estado del pavimento en la próxima ronda.", javierUserId)
                )
            )

            insertIncident(
                database,
                Incident(
                    title = "Contenedor desbordado junto al paseo de Poniente",
                    description = "El contenedor de orgánico está lleno desde hace días y hay bolsas en el suelo.",
                    creationDate = daysAgo(6),
                    status = IncidentStatus.ASIGNADA,
                    priority = IncidentPriority.ALTA,
                    reporterId = paulaUserId,
                    categoryId = containersId,
                    zoneId = ponienteId,
                    technicianId = javierTechnicianId
                ),
                listOf(
                    SeedStatusChange(IncidentStatus.PENDIENTE, IncidentStatus.EN_REVISION, daysAgo(5), "Confirmada la acumulación de residuos.", javierUserId),
                    SeedStatusChange(IncidentStatus.EN_REVISION, IncidentStatus.ASIGNADA, daysAgo(4), "Asignada al técnico de vía pública.", javierUserId)
                )
            )

            val benchIncidentId = insertIncident(
                database,
                Incident(
                    title = "Banco roto en el parque de l'Aigüera",
                    description = "Faltan dos listones del respaldo y hay tornillos sobresaliendo.",
                    creationDate = daysAgo(10),
                    status = IncidentStatus.EN_PROCESO,
                    priority = IncidentPriority.MEDIA,
                    reporterId = carlosUserId,
                    categoryId = furnitureId,
                    zoneId = aigueraId,
                    technicianId = javierTechnicianId
                ),
                listOf(
                    SeedStatusChange(IncidentStatus.PENDIENTE, IncidentStatus.EN_REVISION, daysAgo(9), "Pendiente de valorar el repuesto necesario.", javierUserId),
                    SeedStatusChange(IncidentStatus.EN_REVISION, IncidentStatus.ASIGNADA, daysAgo(8), "Asignada a vía pública.", javierUserId),
                    SeedStatusChange(IncidentStatus.ASIGNADA, IncidentStatus.EN_PROCESO, daysAgo(6), "Repuesto solicitado al almacén municipal.", javierUserId)
                )
            )

            insertIncident(
                database,
                Incident(
                    title = "Farola parpadeando en la calle Gerona",
                    description = "La luz se enciende y se apaga continuamente durante toda la noche.",
                    creationDate = daysAgo(20),
                    resolutionDate = daysAgo(16),
                    status = IncidentStatus.RESUELTA,
                    priority = IncidentPriority.BAJA,
                    reporterId = paulaUserId,
                    categoryId = lightingId,
                    zoneId = rinconId,
                    technicianId = lauraTechnicianId
                ),
                listOf(
                    SeedStatusChange(IncidentStatus.PENDIENTE, IncidentStatus.EN_REVISION, daysAgo(19), "Comprobada la avería en la inspección nocturna.", lauraUserId),
                    SeedStatusChange(IncidentStatus.EN_REVISION, IncidentStatus.ASIGNADA, daysAgo(18), "Asignada al equipo de alumbrado.", lauraUserId),
                    SeedStatusChange(IncidentStatus.ASIGNADA, IncidentStatus.EN_PROCESO, daysAgo(17), "Sustitución de la lámpara programada.", lauraUserId),
                    SeedStatusChange(IncidentStatus.EN_PROCESO, IncidentStatus.RESUELTA, daysAgo(16), "Lámpara LED sustituida y comprobada.", lauraUserId)
                )
            )

            val sewerIncidentId = insertIncident(
                database,
                Incident(
                    title = "Alcantarilla atascada en el paseo de Poniente",
                    description = "Tras la lluvia el agua no desagua y se forma un charco grande en la acera.",
                    creationDate = daysAgo(12),
                    resolutionDate = daysAgo(9),
                    status = IncidentStatus.RESUELTA,
                    priority = IncidentPriority.ALTA,
                    reporterId = carlosUserId,
                    categoryId = sewerId,
                    zoneId = ponienteId,
                    technicianId = javierTechnicianId
                ),
                listOf(
                    SeedStatusChange(IncidentStatus.PENDIENTE, IncidentStatus.EN_REVISION, daysAgo(11), "Revisión del imbornal solicitada.", javierUserId),
                    SeedStatusChange(IncidentStatus.EN_REVISION, IncidentStatus.ASIGNADA, daysAgo(10), "Asignada a saneamiento.", javierUserId),
                    SeedStatusChange(IncidentStatus.ASIGNADA, IncidentStatus.EN_PROCESO, daysAgo(10), "Camión de succión en camino.", javierUserId),
                    SeedStatusChange(IncidentStatus.EN_PROCESO, IncidentStatus.RESUELTA, daysAgo(9), "Colector desatascado y operativo.", javierUserId)
                )
            )

            insertIncident(
                database,
                Incident(
                    title = "Suciedad acumulada en la plaza de la Señoría",
                    description = "Restos de botellas y bolsas tras el fin de semana.",
                    creationDate = daysAgo(8),
                    status = IncidentStatus.RECHAZADA,
                    priority = IncidentPriority.BAJA,
                    reporterId = carlosUserId,
                    categoryId = cleaningId,
                    zoneId = oldTownId
                ),
                listOf(
                    SeedStatusChange(IncidentStatus.PENDIENTE, IncidentStatus.RECHAZADA, daysAgo(7), "Ya existe una limpieza programada para esta zona.", javierUserId)
                )
            )

            database.commentDao().insertAll(
                listOf(
                    Comment(text = "Esta mañana ha tropezado una persona mayor en el mismo sitio.", date = daysAgo(3), incidentId = pavementIncidentId, authorId = carlosUserId),
                    Comment(text = "He solicitado los listones de madera; la reparación será esta semana.", date = daysAgo(6), incidentId = benchIncidentId, authorId = javierUserId),
                    Comment(text = "Gracias por la información.", date = daysAgo(5), incidentId = benchIncidentId, authorId = carlosUserId),
                    Comment(text = "Colector limpiado con camión de succión. Queda operativo.", date = daysAgo(9), incidentId = sewerIncidentId, authorId = javierUserId)
                )
            )
        }
    }

    private suspend fun insertIncident(
        database: FixItDatabase,
        incident: Incident,
        history: List<SeedStatusChange>
    ): Long {
        val incidentId = database.incidentDao().insert(incident)
        database.statusChangeDao().insertAll(
            history.map { step ->
                StatusChange(
                    previousStatus = step.from,
                    newStatus = step.to,
                    date = step.date,
                    reason = step.reason,
                    incidentId = incidentId,
                    userId = step.userId
                )
            }
        )
        return incidentId
    }

    private data class SeedStatusChange(
        val from: IncidentStatus,
        val to: IncidentStatus,
        val date: Long,
        val reason: String,
        val userId: Long
    )

    companion object {
        const val ADMIN_EMAIL = "admin@fixitbenidorm.es"
        const val ADMIN_PASSWORD = "Admin1234!"
        const val TECHNICIAN_LAURA_EMAIL = "laura.martinez@fixitbenidorm.es"
        const val TECHNICIAN_JAVIER_EMAIL = "javier.perez@fixitbenidorm.es"
        const val TECHNICIAN_PASSWORD = "Tecnico1234!"
        const val NEIGHBOR_PAULA_NAME = "Paula Fernández"
        const val NEIGHBOR_PAULA_EMAIL = "paula.fernandez@example.com"
        const val NEIGHBOR_CARLOS_EMAIL = "carlos.ruiz@example.com"
        const val NEIGHBOR_PASSWORD = "Vecino1234!"

        const val LEGACY_NEIGHBOR_ANA_NAME = "Ana García"
        const val LEGACY_NEIGHBOR_ANA_EMAIL = "ana.garcia@example.com"
    }
}
