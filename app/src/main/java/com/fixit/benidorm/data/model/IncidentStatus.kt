package com.fixit.benidorm.data.model

enum class IncidentStatus {
    PENDIENTE,
    EN_REVISION,
    ASIGNADA,
    EN_PROCESO,
    RESUELTA,
    RECHAZADA;

    fun allowedTransitions(): Set<IncidentStatus> = when (this) {
        PENDIENTE -> setOf(EN_REVISION, RECHAZADA)
        EN_REVISION -> setOf(ASIGNADA, RECHAZADA)
        ASIGNADA -> setOf(EN_PROCESO)
        EN_PROCESO -> setOf(RESUELTA)
        RESUELTA, RECHAZADA -> emptySet()
    }

    fun canTransitionTo(target: IncidentStatus): Boolean = target in allowedTransitions()

    val isFinal: Boolean
        get() = allowedTransitions().isEmpty()
}
