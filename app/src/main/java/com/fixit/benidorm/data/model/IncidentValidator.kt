package com.fixit.benidorm.data.model

import com.fixit.benidorm.core.AppError

object IncidentValidator {
    const val TITLE_MIN_LENGTH = 5
    const val TITLE_MAX_LENGTH = 100

    const val DESCRIPTION_MIN_LENGTH = 10
    const val DESCRIPTION_MAX_LENGTH = 1_000

    fun isValidTitle(rawTitle: String): Boolean {
        val trimmedLength = rawTitle.trim().length
        return trimmedLength in TITLE_MIN_LENGTH..TITLE_MAX_LENGTH
    }

    fun isValidDescription(rawDescription: String): Boolean {
        val trimmedLength = rawDescription.trim().length
        return trimmedLength in DESCRIPTION_MIN_LENGTH..DESCRIPTION_MAX_LENGTH
    }

    fun validateForCreation(
        title: String,
        description: String,
        categoryId: Long?,
        zoneId: Long?,
        latitude: Double?,
        longitude: Double?,
        requireCoordinates: Boolean = true
    ): AppError? {
        if (title.isBlank() || description.isBlank() || categoryId == null || zoneId == null) {
            return AppError.REQUIRED_FIELDS_MISSING
        }
        if (!isValidTitle(title)) {
            return AppError.INVALID_TITLE_LENGTH
        }
        if (!isValidDescription(description)) {
            return AppError.INVALID_DESCRIPTION_LENGTH
        }
        if (categoryId <= 0L || zoneId <= 0L) {
            return AppError.INVALID_CATEGORY_OR_ZONE
        }
        if (!CoordinateValidator.areValid(latitude, longitude, requirePresent = requireCoordinates)) {
            return AppError.INVALID_COORDINATES
        }
        return null
    }
}
