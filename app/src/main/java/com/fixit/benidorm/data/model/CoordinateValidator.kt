package com.fixit.benidorm.data.model

object CoordinateValidator {
    private const val MIN_LATITUDE = -90.0
    private const val MAX_LATITUDE = 90.0
    private const val MIN_LONGITUDE = -180.0
    private const val MAX_LONGITUDE = 180.0

    fun areValid(
        latitude: Double?,
        longitude: Double?,
        requirePresent: Boolean = false
    ): Boolean {
        if (latitude == null && longitude == null) {
            return !requirePresent
        }
        if (latitude == null || longitude == null) {
            return false
        }
        if (!latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        if (latitude == 0.0 && longitude == 0.0) {
            return false
        }
        return latitude in MIN_LATITUDE..MAX_LATITUDE &&
            longitude in MIN_LONGITUDE..MAX_LONGITUDE
    }
}
