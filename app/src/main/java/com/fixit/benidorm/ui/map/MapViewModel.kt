package com.fixit.benidorm.ui.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.local.relation.IncidentWithSummary
import com.fixit.benidorm.data.model.CoordinateValidator
import com.fixit.benidorm.data.model.IncidentFilter
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.UserRole
import com.fixit.benidorm.data.repository.IncidentRepository
import com.fixit.benidorm.data.session.SessionManager
import com.fixit.benidorm.data.session.UserSession
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SelectedMapPoint(
    val latitude: Double,
    val longitude: Double
) {
    fun toLatLng(): LatLng = LatLng(latitude, longitude)
}

sealed interface MapPostSaveEvent {
    val incidentId: Long
    val location: LatLng

    data class SavedVisible(
        override val incidentId: Long,
        override val location: LatLng
    ) : MapPostSaveEvent

    data class SavedHiddenByFilter(
        override val incidentId: Long,
        override val location: LatLng,
        val activeFilter: IncidentStatus
    ) : MapPostSaveEvent
}

data class MapUiState(
    val isSessionVerified: Boolean = false,
    val session: UserSession? = null,
    val cameraPosition: CameraPosition = MapViewModel.DEFAULT_BENIDORM_CAMERA,
    val selectedStatus: IncidentStatus? = null,
    val mapIncidents: List<IncidentWithSummary> = emptyList(),
    val selectedSavedIncident: IncidentWithSummary? = null,
    val isSelectionModeActive: Boolean = false,
    val isRelocatingForDraft: Boolean = false,
    val selectedPoint: SelectedMapPoint? = null,
    val pendingReportPoint: SelectedMapPoint? = null,
    val postSaveEvent: MapPostSaveEvent? = null
) {
    val canReportIncidents: Boolean
        get() = session?.role == UserRole.VECINO
}

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModel(
    private val sessionManager: SessionManager,
    private val incidentRepository: IncidentRepository
) : ViewModel() {
    private val isSessionVerified = MutableStateFlow(false)
    private val savedCameraPosition = MutableStateFlow(DEFAULT_BENIDORM_CAMERA)
    private val selectedStatus = MutableStateFlow<IncidentStatus?>(null)
    private val selectedSavedIncidentId = MutableStateFlow<Long?>(null)

    private val isSelectionModeActive = MutableStateFlow(false)
    private val isRelocatingForDraft = MutableStateFlow(false)
    private val previousRelocationPoint = MutableStateFlow<SelectedMapPoint?>(null)
    private val selectedPoint = MutableStateFlow<SelectedMapPoint?>(null)
    private val pendingReportPoint = MutableStateFlow<SelectedMapPoint?>(null)
    private val postSaveEvent = MutableStateFlow<MapPostSaveEvent?>(null)

    val currentCameraPosition: CameraPosition
        get() = savedCameraPosition.value

    init {
        viewModelScope.launch {
            sessionManager.restoreSessionFromDatabase()
            isSessionVerified.value = true
        }
        viewModelScope.launch {
            sessionManager.currentSession.collect { session ->
                if (session == null || session.role != UserRole.VECINO) {
                    isSelectionModeActive.value = false
                    isRelocatingForDraft.value = false
                    previousRelocationPoint.value = null
                    selectedPoint.value = null
                    pendingReportPoint.value = null
                }
                if (session == null) {
                    savedCameraPosition.value = DEFAULT_BENIDORM_CAMERA
                    selectedSavedIncidentId.value = null
                    postSaveEvent.value = null
                }
            }
        }
    }

    private val visibleGeoIncidentsFlow = combine(
        sessionManager.currentSession,
        selectedStatus
    ) { session, statusFilter ->
        session to statusFilter
    }.flatMapLatest { (session, statusFilter) ->
        if (session == null) {
            flowOf(emptyList())
        } else {
            incidentRepository.observeVisibleIncidents(
                actingUserId = session.userId,
                filter = IncidentFilter(status = statusFilter)
            ).map { result ->
                when (result) {
                    is AppResult.Success -> result.data.filter { item ->
                        CoordinateValidator.areValid(
                            item.incident.latitude,
                            item.incident.longitude,
                            requirePresent = true
                        )
                    }

                    is AppResult.Failure -> {
                        if (result.error == AppError.USER_NOT_FOUND) {
                            sessionManager.clearSession()
                        }
                        emptyList()
                    }
                }
            }
        }
    }

    private val selectionFlow = combine(
        isSelectionModeActive,
        isRelocatingForDraft,
        selectedPoint,
        pendingReportPoint,
        postSaveEvent
    ) { selectingMode, relocating, point, pendingPoint, saveEvent ->
        SelectionState(
            isSelectionModeActive = selectingMode,
            isRelocatingForDraft = relocating,
            selectedPoint = point,
            pendingReportPoint = pendingPoint,
            postSaveEvent = saveEvent
        )
    }

    private val mapDataFlow = combine(
        selectedStatus,
        visibleGeoIncidentsFlow,
        selectedSavedIncidentId
    ) { statusFilter, geoIncidents, selectedId ->
        val selectedSummary = selectedId?.let { id ->
            geoIncidents.firstOrNull { it.incident.incidentId == id }
        }
        Triple(statusFilter, geoIncidents, selectedSummary)
    }

    val uiState: StateFlow<MapUiState> = combine(
        isSessionVerified,
        sessionManager.currentSession,
        savedCameraPosition,
        mapDataFlow,
        selectionFlow
    ) { verified, session, camera, (statusFilter, geoIncidents, selectedIncident), selection ->
        MapUiState(
            isSessionVerified = verified,
            session = session,
            cameraPosition = camera,
            selectedStatus = statusFilter,
            mapIncidents = geoIncidents,
            selectedSavedIncident = selectedIncident,
            isSelectionModeActive = selection.isSelectionModeActive,
            isRelocatingForDraft = selection.isRelocatingForDraft,
            selectedPoint = selection.selectedPoint,
            pendingReportPoint = selection.pendingReportPoint,
            postSaveEvent = selection.postSaveEvent
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = MapUiState(
            session = sessionManager.currentSession.value,
            cameraPosition = savedCameraPosition.value
        )
    )

    fun saveCameraPosition(position: CameraPosition) {
        savedCameraPosition.value = position
    }

    fun resetCameraToBenidorm(): CameraPosition {
        savedCameraPosition.value = DEFAULT_BENIDORM_CAMERA
        return DEFAULT_BENIDORM_CAMERA
    }

    fun setStatusFilter(status: IncidentStatus?) {
        selectedStatus.value = status
    }

    fun selectSavedIncident(incidentId: Long) {
        if (!isRelocatingForDraft.value) {
            selectedPoint.value = null
            isSelectionModeActive.value = false
        }
        selectedSavedIncidentId.value = incidentId
    }

    fun clearSelectedSavedIncident() {
        selectedSavedIncidentId.value = null
    }

    fun startLocationSelectionMode() {
        val session = sessionManager.currentSession.value ?: return
        if (session.role != UserRole.VECINO) return
        selectedSavedIncidentId.value = null
        selectedPoint.value = null
        isSelectionModeActive.value = true
    }

    fun startRelocatingDraftPoint(currentDraftPoint: SelectedMapPoint) {
        val session = sessionManager.currentSession.value ?: return
        if (session.role != UserRole.VECINO) return
        if (!CoordinateValidator.areValid(
                currentDraftPoint.latitude,
                currentDraftPoint.longitude,
                requirePresent = true
            )
        ) {
            return
        }
        selectedSavedIncidentId.value = null
        isSelectionModeActive.value = false
        isRelocatingForDraft.value = true
        previousRelocationPoint.value = currentDraftPoint
        selectedPoint.value = currentDraftPoint
        pendingReportPoint.value = currentDraftPoint

        val targetZoom = maxOf(savedCameraPosition.value.zoom, FOCUSED_INCIDENT_ZOOM)
        savedCameraPosition.value =
            CameraPosition.fromLatLngZoom(currentDraftPoint.toLatLng(), targetZoom)
    }

    fun cancelRelocationAndRestorePreviousPoint(): SelectedMapPoint? {
        if (!isRelocatingForDraft.value) return null
        val restored = previousRelocationPoint.value
        isRelocatingForDraft.value = false
        previousRelocationPoint.value = null
        selectedPoint.value = restored
        pendingReportPoint.value = restored
        return restored
    }

    fun selectPointOnMap(latLng: LatLng) {
        selectedSavedIncidentId.value = null
        val session = sessionManager.currentSession.value ?: return
        if (session.role != UserRole.VECINO) return
        if (!CoordinateValidator.areValid(latLng.latitude, latLng.longitude, requirePresent = true)) {
            return
        }
        selectedPoint.value = SelectedMapPoint(
            latitude = latLng.latitude,
            longitude = latLng.longitude
        )
        isSelectionModeActive.value = false
    }

    fun cancelLocationSelection() {
        selectedPoint.value = null
        isSelectionModeActive.value = false
        isRelocatingForDraft.value = false
        previousRelocationPoint.value = null
        pendingReportPoint.value = null
    }

    fun confirmSelectedPointForReport(): SelectedMapPoint? {
        val session = sessionManager.currentSession.value ?: return null
        if (session.role != UserRole.VECINO) return null
        val point = selectedPoint.value ?: return null
        pendingReportPoint.value = point
        isRelocatingForDraft.value = false
        previousRelocationPoint.value = null
        return point
    }

    fun onIncidentCreated(incidentId: Long, latitude: Double, longitude: Double) {
        cancelLocationSelection()
        val location = LatLng(latitude, longitude)
        val targetZoom = maxOf(savedCameraPosition.value.zoom, FOCUSED_INCIDENT_ZOOM)
        savedCameraPosition.value = CameraPosition.fromLatLngZoom(location, targetZoom)

        val activeFilter = selectedStatus.value
        if (activeFilter != null && activeFilter != IncidentStatus.PENDIENTE) {
            selectedSavedIncidentId.value = null
            postSaveEvent.value = MapPostSaveEvent.SavedHiddenByFilter(
                incidentId = incidentId,
                location = location,
                activeFilter = activeFilter
            )
        } else {
            selectedSavedIncidentId.value = incidentId
            postSaveEvent.value = MapPostSaveEvent.SavedVisible(
                incidentId = incidentId,
                location = location
            )
        }
    }

    fun clearFilterAndFocusIncident(incidentId: Long, location: LatLng) {
        selectedStatus.value = null
        selectedSavedIncidentId.value = incidentId
        val targetZoom = maxOf(savedCameraPosition.value.zoom, FOCUSED_INCIDENT_ZOOM)
        savedCameraPosition.value = CameraPosition.fromLatLngZoom(location, targetZoom)
    }

    fun consumePostSaveEvent() {
        postSaveEvent.value = null
    }

    private data class SelectionState(
        val isSelectionModeActive: Boolean,
        val isRelocatingForDraft: Boolean,
        val selectedPoint: SelectedMapPoint?,
        val pendingReportPoint: SelectedMapPoint?,
        val postSaveEvent: MapPostSaveEvent?
    )

    companion object {
        val BENIDORM_CENTER = LatLng(38.5411, -0.1225)
        const val BENIDORM_DEFAULT_ZOOM = 14.3f
        const val FOCUSED_INCIDENT_ZOOM = 16.0f

        val DEFAULT_BENIDORM_CAMERA: CameraPosition =
            CameraPosition.fromLatLngZoom(BENIDORM_CENTER, BENIDORM_DEFAULT_ZOOM)
    }
}
