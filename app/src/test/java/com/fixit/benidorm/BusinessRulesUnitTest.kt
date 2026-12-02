package com.fixit.benidorm

import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.security.PasswordHasher
import com.fixit.benidorm.data.model.CoordinateValidator
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.IncidentValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BusinessRulesUnitTest {
    private val passwordHasher = PasswordHasher(iterations = 10_000)

    @Test
    fun passwordHasher_generatesSaltedHashAndVerifiesCorrectly() {
        val rawPassword = "MiPasswordSegura123!"
        val hash1 = passwordHasher.hash(rawPassword)
        val hash2 = passwordHasher.hash(rawPassword)

        assertNotEquals(rawPassword, hash1)
        assertNotEquals(hash1, hash2)

        assertTrue(passwordHasher.verify(rawPassword, hash1))
        assertTrue(passwordHasher.verify(rawPassword, hash2))
        assertFalse(passwordHasher.verify("OtraPassword", hash1))
    }

    @Test
    fun incidentStatus_enforcesValidTransitionsOnly() {
        assertFalse(IncidentStatus.PENDIENTE.canTransitionTo(IncidentStatus.RESUELTA))

        assertTrue(IncidentStatus.PENDIENTE.canTransitionTo(IncidentStatus.EN_REVISION))
        assertTrue(IncidentStatus.PENDIENTE.canTransitionTo(IncidentStatus.RECHAZADA))
        assertFalse(IncidentStatus.PENDIENTE.canTransitionTo(IncidentStatus.ASIGNADA))

        assertTrue(IncidentStatus.EN_REVISION.canTransitionTo(IncidentStatus.ASIGNADA))
        assertTrue(IncidentStatus.EN_REVISION.canTransitionTo(IncidentStatus.RECHAZADA))
        assertFalse(IncidentStatus.EN_REVISION.canTransitionTo(IncidentStatus.RESUELTA))

        assertTrue(IncidentStatus.ASIGNADA.canTransitionTo(IncidentStatus.EN_PROCESO))
        assertFalse(IncidentStatus.ASIGNADA.canTransitionTo(IncidentStatus.RESUELTA))

        assertTrue(IncidentStatus.EN_PROCESO.canTransitionTo(IncidentStatus.RESUELTA))

        assertTrue(IncidentStatus.RESUELTA.isFinal)
        assertTrue(IncidentStatus.RECHAZADA.isFinal)
    }

    @Test
    fun coordinateValidator_enforcesPresenceRangesAndRejectsZeroZero() {
        assertTrue(CoordinateValidator.areValid(null, null, requirePresent = false))
        assertFalse(CoordinateValidator.areValid(null, null, requirePresent = true))

        assertFalse(CoordinateValidator.areValid(38.5411, null))
        assertFalse(CoordinateValidator.areValid(null, -0.1225))

        assertFalse(CoordinateValidator.areValid(0.0, 0.0))

        assertFalse(CoordinateValidator.areValid(91.0, -0.1225))
        assertFalse(CoordinateValidator.areValid(-90.5, -0.1225))
        assertFalse(CoordinateValidator.areValid(38.5411, 181.0))
        assertFalse(CoordinateValidator.areValid(38.5411, -180.1))
        assertFalse(CoordinateValidator.areValid(Double.NaN, -0.1225))
        assertFalse(CoordinateValidator.areValid(38.5411, Double.POSITIVE_INFINITY))

        assertTrue(CoordinateValidator.areValid(38.5411, -0.1225, requirePresent = true))
        assertTrue(CoordinateValidator.areValid(38.5362, -0.1318, requirePresent = true))
    }

    @Test
    fun incidentValidator_enforcesLengthLimitsRejectsWhitespaceAndValidatesCoordinates() {
        assertEquals(
            AppError.REQUIRED_FIELDS_MISSING,
            IncidentValidator.validateForCreation(
                title = "     ",
                description = "Descripción suficientemente larga",
                categoryId = 1L,
                zoneId = 1L,
                latitude = 38.5411,
                longitude = -0.1225
            )
        )
        assertEquals(
            AppError.REQUIRED_FIELDS_MISSING,
            IncidentValidator.validateForCreation(
                title = "Farola apagada",
                description = "   \n  ",
                categoryId = 1L,
                zoneId = 1L,
                latitude = 38.5411,
                longitude = -0.1225
            )
        )

        assertEquals(
            AppError.INVALID_TITLE_LENGTH,
            IncidentValidator.validateForCreation(
                title = "  Sol ",
                description = "Descripción suficientemente larga",
                categoryId = 1L,
                zoneId = 1L,
                latitude = 38.5411,
                longitude = -0.1225
            )
        )
        assertEquals(
            AppError.INVALID_TITLE_LENGTH,
            IncidentValidator.validateForCreation(
                title = "A".repeat(101),
                description = "Descripción suficientemente larga",
                categoryId = 1L,
                zoneId = 1L,
                latitude = 38.5411,
                longitude = -0.1225
            )
        )

        assertEquals(
            AppError.INVALID_DESCRIPTION_LENGTH,
            IncidentValidator.validateForCreation(
                title = "Farola apagada",
                description = "Muy corta",
                categoryId = 1L,
                zoneId = 1L,
                latitude = 38.5411,
                longitude = -0.1225
            )
        )
        assertEquals(
            AppError.INVALID_DESCRIPTION_LENGTH,
            IncidentValidator.validateForCreation(
                title = "Farola apagada",
                description = "D".repeat(1_001),
                categoryId = 1L,
                zoneId = 1L,
                latitude = 38.5411,
                longitude = -0.1225
            )
        )

        assertEquals(
            AppError.INVALID_COORDINATES,
            IncidentValidator.validateForCreation(
                title = "Farola apagada",
                description = "Descripción válida de prueba en Benidorm",
                categoryId = 1L,
                zoneId = 1L,
                latitude = null,
                longitude = null,
                requireCoordinates = true
            )
        )

        assertNull(
            IncidentValidator.validateForCreation(
                title = "Farola apagada en Levante",
                description = "La luminaria frente al paseo marítimo no enciende de noche.",
                categoryId = 1L,
                zoneId = 2L,
                latitude = 38.53845,
                longitude = -0.12195,
                requireCoordinates = true
            )
        )
    }
}
