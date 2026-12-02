package com.fixit.benidorm.ui.incident

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.local.entity.Category
import com.fixit.benidorm.data.local.entity.Zone
import com.fixit.benidorm.data.model.CoordinateValidator
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.IncidentValidator
import com.fixit.benidorm.data.model.UserRole
import com.fixit.benidorm.data.repository.CategoryRepository
import com.fixit.benidorm.data.repository.IncidentRepository
import com.fixit.benidorm.data.repository.ZoneRepository
import com.fixit.benidorm.data.session.SessionManager
import com.fixit.benidorm.data.session.UserSession
import com.fixit.benidorm.data.storage.ImageStorageError
import com.fixit.benidorm.data.storage.ImageStorageManager
import com.fixit.benidorm.data.storage.ImageStorageResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream

enum class CreateIncidentFormStatus {
    LOADING,
    READY,
    SAVING,
    ERROR,
    SAVED
}

data class SavedIncidentResult(
    val incidentId: Long,
    val latitude: Double,
    val longitude: Double
)

data class CreateIncidentUiState(
    val status: CreateIncidentFormStatus = CreateIncidentFormStatus.LOADING,
    val isSessionVerified: Boolean = false,
    val session: UserSession? = null,
    val isCatalogLoaded: Boolean = false,
    val categories: List<Category> = emptyList(),
    val zones: List<Zone> = emptyList(),
    val title: String = "",
    val description: String = "",
    val selectedCategoryId: Long? = null,
    val selectedZoneId: Long? = null,
    val selectedPriority: IncidentPriority = IncidentPriority.MEDIA,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val draftPhotoPath: String? = null,
    val isProcessingPhoto: Boolean = false,
    val titleError: AppError? = null,
    val descriptionError: AppError? = null,
    val categoryError: AppError? = null,
    val zoneError: AppError? = null,
    val locationError: AppError? = null,
    val photoError: AppError? = null,
    val generalError: AppError? = null,
    val savedResult: SavedIncidentResult? = null
) {
    val isMissingCatalogData: Boolean
        get() = isCatalogLoaded && (categories.isEmpty() || zones.isEmpty())

    val hasValidCoordinates: Boolean
        get() = CoordinateValidator.areValid(latitude, longitude, requirePresent = true)

    val hasDraftPhoto: Boolean
        get() = !draftPhotoPath.isNullOrBlank()

    val isSaveEnabled: Boolean
        get() = status != CreateIncidentFormStatus.LOADING &&
            status != CreateIncidentFormStatus.SAVING &&
            !isProcessingPhoto &&
            !isMissingCatalogData &&
            hasValidCoordinates
}

class CreateIncidentViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val sessionManager: SessionManager,
    private val incidentRepository: IncidentRepository,
    categoryRepository: CategoryRepository,
    zoneRepository: ZoneRepository,
    private val imageStorageManager: ImageStorageManager? = null
) : ViewModel() {
    private val isSessionVerified = MutableStateFlow(false)
    private val isCatalogLoaded = MutableStateFlow(false)
    private val formState = MutableStateFlow(restoreFormStateFromSavedStateHandle())

    private var isSubmitInProgress = false
    private var photoImportJob: Job? = null
    private var photoSelectionGeneration: Long = 0L

    init {
        viewModelScope.launch {
            sessionManager.restoreSessionFromDatabase()
            isSessionVerified.value = true
        }
        viewModelScope.launch {
            verifyRestoredDraftPhotoAndCleanupStaleFiles()
        }
    }

    private suspend fun verifyRestoredDraftPhotoAndCleanupStaleFiles() {
        val manager = imageStorageManager ?: return
        val restoredPhotoPath = formState.value.draftPhotoPath
        if (!restoredPhotoPath.isNullOrBlank() && !manager.doesRelativePhotoExist(restoredPhotoPath)) {
            savedStateHandle[KEY_DRAFT_PHOTO_PATH] = null
            formState.update {
                it.copy(
                    draftPhotoPath = null,
                    photoError = AppError.PHOTO_DRAFT_MISSING
                )
            }
        }
        manager.cleanupAbandonedDrafts(activeDraftRelativePath = formState.value.draftPhotoPath)
    }

    private val catalogFlow = combine(
        categoryRepository.observeCategories(),
        zoneRepository.observeZones()
    ) { categories, zones ->
        isCatalogLoaded.value = true
        categories to zones
    }

    private val sessionAndCatalogFlow = combine(
        isSessionVerified,
        sessionManager.currentSession,
        isCatalogLoaded,
        catalogFlow
    ) { verified, session, catalogReady, (categories, zones) ->
        SessionAndCatalog(
            isSessionVerified = verified,
            session = session,
            isCatalogLoaded = catalogReady,
            categories = categories,
            zones = zones
        )
    }

    val uiState: StateFlow<CreateIncidentUiState> = combine(
        sessionAndCatalogFlow,
        formState
    ) { sessionCatalog, form ->
        val resolvedCategoryId = form.selectedCategoryId?.takeIf { id ->
            !sessionCatalog.isCatalogLoaded || sessionCatalog.categories.any { it.categoryId == id }
        }
        val resolvedZoneId = form.selectedZoneId?.takeIf { id ->
            !sessionCatalog.isCatalogLoaded || sessionCatalog.zones.any { it.zoneId == id }
        }

        val status = when {
            form.savedResult != null -> CreateIncidentFormStatus.SAVED
            form.isSaving -> CreateIncidentFormStatus.SAVING
            !sessionCatalog.isSessionVerified || !sessionCatalog.isCatalogLoaded ->
                CreateIncidentFormStatus.LOADING
            form.hasAnyError ||
                (sessionCatalog.isCatalogLoaded &&
                    (sessionCatalog.categories.isEmpty() || sessionCatalog.zones.isEmpty())) ->
                CreateIncidentFormStatus.ERROR
            else -> CreateIncidentFormStatus.READY
        }

        CreateIncidentUiState(
            status = status,
            isSessionVerified = sessionCatalog.isSessionVerified,
            session = sessionCatalog.session,
            isCatalogLoaded = sessionCatalog.isCatalogLoaded,
            categories = sessionCatalog.categories,
            zones = sessionCatalog.zones,
            title = form.title,
            description = form.description,
            selectedCategoryId = resolvedCategoryId,
            selectedZoneId = resolvedZoneId,
            selectedPriority = form.selectedPriority,
            latitude = form.latitude,
            longitude = form.longitude,
            draftPhotoPath = form.draftPhotoPath,
            isProcessingPhoto = form.isProcessingPhoto,
            titleError = form.titleError,
            descriptionError = form.descriptionError,
            categoryError = form.categoryError,
            zoneError = form.zoneError,
            locationError = form.locationError,
            photoError = form.photoError,
            generalError = form.generalError,
            savedResult = form.savedResult
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = CreateIncidentUiState()
    )

    fun setConfirmedLocation(latitude: Double, longitude: Double) {
        if (!CoordinateValidator.areValid(latitude, longitude, requirePresent = true)) {
            formState.update { it.copy(locationError = AppError.INVALID_COORDINATES) }
            return
        }
        val hadActiveDraft = savedStateHandle.get<Boolean>(KEY_HAS_ACTIVE_DRAFT) == true
        if (!hadActiveDraft) {
            savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = true
            savedStateHandle[KEY_INITIAL_LATITUDE] = latitude
            savedStateHandle[KEY_INITIAL_LONGITUDE] = longitude
        }
        savedStateHandle[KEY_LATITUDE] = latitude
        savedStateHandle[KEY_LONGITUDE] = longitude

        formState.update {
            it.copy(
                latitude = latitude,
                longitude = longitude,
                locationError = null,
                generalError = null
            )
        }
    }

    fun ensureLocationInitializedFromArgs(argLatitude: Double?, argLongitude: Double?) {
        val current = formState.value
        if (current.latitude == null || current.longitude == null) {
            if (argLatitude != null && argLongitude != null &&
                CoordinateValidator.areValid(argLatitude, argLongitude, requirePresent = true)
            ) {
                setConfirmedLocation(argLatitude, argLongitude)
            }
        }
    }

    fun verifyActiveDraftPhotoExists() {
        val manager = imageStorageManager ?: return
        val currentPath = formState.value.draftPhotoPath ?: return
        if (formState.value.isProcessingPhoto) return

        viewModelScope.launch {
            if (!manager.doesRelativePhotoExist(currentPath)) {
                if (formState.value.draftPhotoPath == currentPath) {
                    savedStateHandle[KEY_DRAFT_PHOTO_PATH] = null
                    formState.update {
                        it.copy(
                            draftPhotoPath = null,
                            photoError = AppError.PHOTO_DRAFT_MISSING
                        )
                    }
                }
            }
        }
    }

    fun onTitleChanged(newTitle: String) {
        if (formState.value.title == newTitle) return
        savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = true
        savedStateHandle[KEY_TITLE] = newTitle
        formState.update {
            it.copy(
                title = newTitle,
                titleError = null,
                generalError = null
            )
        }
    }

    fun onDescriptionChanged(newDescription: String) {
        if (formState.value.description == newDescription) return
        savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = true
        savedStateHandle[KEY_DESCRIPTION] = newDescription
        formState.update {
            it.copy(
                description = newDescription,
                descriptionError = null,
                generalError = null
            )
        }
    }

    fun onCategorySelected(categoryId: Long) {
        savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = true
        savedStateHandle[KEY_CATEGORY_ID] = categoryId
        formState.update {
            it.copy(
                selectedCategoryId = categoryId,
                categoryError = null,
                generalError = null
            )
        }
    }

    fun onZoneSelected(zoneId: Long) {
        savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = true
        savedStateHandle[KEY_ZONE_ID] = zoneId
        formState.update {
            it.copy(
                selectedZoneId = zoneId,
                zoneError = null,
                generalError = null
            )
        }
    }

    fun onPrioritySelected(priority: IncidentPriority) {
        savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = true
        savedStateHandle[KEY_PRIORITY] = priority.name
        formState.update {
            it.copy(selectedPriority = priority)
        }
    }

    fun onPhotoPicked(uri: Uri?) {
        if (uri == null) return
        val manager = imageStorageManager ?: return
        startPhotoImport { manager.importDraftPhotoFromUri(uri) }
    }

    internal fun onPhotoStreamPicked(openStream: () -> InputStream?) {
        val manager = imageStorageManager ?: return
        startPhotoImport { manager.importDraftPhotoFromStreams(openStream) }
    }

    private fun startPhotoImport(importBlock: suspend () -> ImageStorageResult<String>) {
        if (isSubmitInProgress || formState.value.isSaving) return
        val manager = imageStorageManager ?: return

        val currentGeneration = ++photoSelectionGeneration
        photoImportJob?.cancel()

        val previousDraftPhotoPath = formState.value.draftPhotoPath
        formState.update {
            it.copy(
                isProcessingPhoto = true,
                photoError = null,
                generalError = null
            )
        }

        photoImportJob = viewModelScope.launch {
            val result = importBlock()
            if (currentGeneration != photoSelectionGeneration) {
                if (result is ImageStorageResult.Success) {
                    manager.deleteDraftPhotoIfTemp(result.data)
                }
                return@launch
            }

            when (result) {
                is ImageStorageResult.Success -> {
                    val newRelativePath = result.data
                    savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = true
                    savedStateHandle[KEY_DRAFT_PHOTO_PATH] = newRelativePath
                    formState.update {
                        it.copy(
                            draftPhotoPath = newRelativePath,
                            isProcessingPhoto = false,
                            photoError = null
                        )
                    }
                    if (!previousDraftPhotoPath.isNullOrBlank() &&
                        previousDraftPhotoPath != newRelativePath
                    ) {
                        manager.deleteDraftPhotoIfTemp(previousDraftPhotoPath)
                    }
                }

                is ImageStorageResult.Failure -> {
                    formState.update {
                        it.copy(
                            isProcessingPhoto = false,
                            photoError = mapImageStorageError(result.error)
                        )
                    }
                }
            }
        }
    }

    fun removeDraftPhoto() {
        if (isSubmitInProgress || formState.value.isSaving) return
        ++photoSelectionGeneration
        photoImportJob?.cancel()

        val previousPath = formState.value.draftPhotoPath
        savedStateHandle[KEY_DRAFT_PHOTO_PATH] = null
        formState.update {
            it.copy(
                draftPhotoPath = null,
                isProcessingPhoto = false,
                photoError = null
            )
        }
        if (!previousPath.isNullOrBlank()) {
            viewModelScope.launch {
                imageStorageManager?.deleteDraftPhotoIfTemp(previousPath)
            }
        }
    }

    fun hasUnsavedChanges(): Boolean {
        val current = formState.value
        val initialLat = savedStateHandle.get<Double>(KEY_INITIAL_LATITUDE)
        val initialLng = savedStateHandle.get<Double>(KEY_INITIAL_LONGITUDE)

        val locationChanged = current.latitude != null && current.longitude != null &&
            initialLat != null && initialLng != null &&
            (current.latitude != initialLat || current.longitude != initialLng)

        return current.title.isNotBlank() ||
            current.description.isNotBlank() ||
            current.selectedCategoryId != null ||
            current.selectedZoneId != null ||
            current.selectedPriority != IncidentPriority.MEDIA ||
            !current.draftPhotoPath.isNullOrBlank() ||
            locationChanged
    }

    fun submitIncident() {
        val currentForm = formState.value
        if (isSubmitInProgress || currentForm.isSaving || currentForm.isProcessingPhoto) return

        val state = uiState.value
        if (state.isMissingCatalogData) {
            formState.update {
                it.copy(generalError = AppError.INVALID_CATEGORY_OR_ZONE)
            }
            return
        }

        val currentTitle = currentForm.title
        val currentDescription = currentForm.description
        val currentCategoryId = currentForm.selectedCategoryId
        val currentZoneId = currentForm.selectedZoneId
        val currentPriority = currentForm.selectedPriority
        val currentLat = currentForm.latitude
        val currentLng = currentForm.longitude
        val currentDraftPhotoPath = currentForm.draftPhotoPath

        val titleErr = when {
            currentTitle.isBlank() -> AppError.REQUIRED_FIELDS_MISSING
            !IncidentValidator.isValidTitle(currentTitle) -> AppError.INVALID_TITLE_LENGTH
            else -> null
        }
        val descErr = when {
            currentDescription.isBlank() -> AppError.REQUIRED_FIELDS_MISSING
            !IncidentValidator.isValidDescription(currentDescription) -> AppError.INVALID_DESCRIPTION_LENGTH
            else -> null
        }
        val catErr = if (currentCategoryId == null) AppError.REQUIRED_FIELDS_MISSING else null
        val zoneErr = if (currentZoneId == null) AppError.REQUIRED_FIELDS_MISSING else null
        val locErr = if (!CoordinateValidator.areValid(currentLat, currentLng, requirePresent = true)) {
            AppError.INVALID_COORDINATES
        } else {
            null
        }

        if (titleErr != null || descErr != null || catErr != null || zoneErr != null || locErr != null) {
            formState.update {
                it.copy(
                    titleError = titleErr,
                    descriptionError = descErr,
                    categoryError = catErr,
                    zoneError = zoneErr,
                    locationError = locErr,
                    generalError = null
                )
            }
            return
        }

        isSubmitInProgress = true
        formState.update {
            it.copy(
                isSaving = true,
                titleError = null,
                descriptionError = null,
                categoryError = null,
                zoneError = null,
                locationError = null,
                photoError = null,
                generalError = null
            )
        }

        viewModelScope.launch {
            var promotedSavedPhotoPath: String? = null
            try {
                val verifiedSession = sessionManager.restoreSessionFromDatabase()
                if (verifiedSession == null) {
                    formState.update {
                        it.copy(isSaving = false, generalError = AppError.USER_NOT_FOUND)
                    }
                    return@launch
                }
                if (verifiedSession.role != UserRole.VECINO) {
                    formState.update {
                        it.copy(isSaving = false, generalError = AppError.PERMISSION_DENIED)
                    }
                    return@launch
                }

                if (!currentDraftPhotoPath.isNullOrBlank()) {
                    val manager = imageStorageManager
                    if (manager == null) {
                        formState.update {
                            it.copy(isSaving = false, photoError = AppError.PHOTO_STORAGE_FAILED)
                        }
                        return@launch
                    }
                    when (val promoteResult = manager.promoteDraftToSavedPhoto(currentDraftPhotoPath)) {
                        is ImageStorageResult.Success -> {
                            promotedSavedPhotoPath = promoteResult.data
                        }

                        is ImageStorageResult.Failure -> {
                            val mappedError = mapImageStorageError(promoteResult.error)
                            if (promoteResult.error == ImageStorageError.DRAFT_FILE_MISSING) {
                                savedStateHandle[KEY_DRAFT_PHOTO_PATH] = null
                                formState.update {
                                    it.copy(
                                        isSaving = false,
                                        draftPhotoPath = null,
                                        photoError = mappedError
                                    )
                                }
                            } else {
                                formState.update {
                                    it.copy(isSaving = false, photoError = mappedError)
                                }
                            }
                            return@launch
                        }
                    }
                }

                val result = incidentRepository.createIncident(
                    reporterId = verifiedSession.userId,
                    title = currentTitle,
                    description = currentDescription,
                    categoryId = currentCategoryId,
                    zoneId = currentZoneId,
                    priority = currentPriority,
                    photoPath = promotedSavedPhotoPath,
                    latitude = currentLat,
                    longitude = currentLng,
                    requireCoordinates = true
                )

                when (result) {
                    is AppResult.Success -> {
                        if (!currentDraftPhotoPath.isNullOrBlank()) {
                            imageStorageManager?.deleteDraftPhotoIfTemp(currentDraftPhotoPath)
                        }
                        val confirmedLat = currentLat!!
                        val confirmedLng = currentLng!!
                        resetSavedStateHandleFields()
                        formState.value = FormDraftState(
                            savedResult = SavedIncidentResult(
                                incidentId = result.data,
                                latitude = confirmedLat,
                                longitude = confirmedLng
                            )
                        )
                    }

                    is AppResult.Failure -> {
                        if (!promotedSavedPhotoPath.isNullOrBlank()) {
                            imageStorageManager?.rollbackCommittedSavedPhoto(promotedSavedPhotoPath)
                        }
                        formState.update { current ->
                            applyRepositoryError(current.copy(isSaving = false), result.error)
                        }
                    }
                }
            } catch (e: Exception) {
                if (!promotedSavedPhotoPath.isNullOrBlank()) {
                    imageStorageManager?.rollbackCommittedSavedPhoto(promotedSavedPhotoPath)
                }
                formState.update {
                    it.copy(isSaving = false, generalError = AppError.PHOTO_STORAGE_FAILED)
                }
            } finally {
                isSubmitInProgress = false
                if (formState.value.isSaving) {
                    formState.update { it.copy(isSaving = false) }
                }
            }
        }
    }

    fun consumeSavedResult() {
        if (formState.value.savedResult != null) {
            formState.update { it.copy(savedResult = null) }
        }
    }

    fun clearDraft() {
        ++photoSelectionGeneration
        photoImportJob?.cancel()
        val draftPhotoToDelete = formState.value.draftPhotoPath
        resetSavedStateHandleFields()
        formState.value = FormDraftState()
        if (!draftPhotoToDelete.isNullOrBlank()) {
            viewModelScope.launch {
                imageStorageManager?.deleteDraftPhotoIfTemp(draftPhotoToDelete)
            }
        }
    }

    private fun restoreFormStateFromSavedStateHandle(): FormDraftState {
        val priorityName = savedStateHandle.get<String>(KEY_PRIORITY) ?: IncidentPriority.MEDIA.name
        val priority = runCatching { IncidentPriority.valueOf(priorityName) }
            .getOrDefault(IncidentPriority.MEDIA)
        return FormDraftState(
            title = savedStateHandle.get<String>(KEY_TITLE).orEmpty(),
            description = savedStateHandle.get<String>(KEY_DESCRIPTION).orEmpty(),
            selectedCategoryId = savedStateHandle.get<Long?>(KEY_CATEGORY_ID),
            selectedZoneId = savedStateHandle.get<Long?>(KEY_ZONE_ID),
            selectedPriority = priority,
            latitude = savedStateHandle.get<Double?>(KEY_LATITUDE),
            longitude = savedStateHandle.get<Double?>(KEY_LONGITUDE),
            draftPhotoPath = savedStateHandle.get<String?>(KEY_DRAFT_PHOTO_PATH)
        )
    }

    private fun resetSavedStateHandleFields() {
        savedStateHandle[KEY_HAS_ACTIVE_DRAFT] = false
        savedStateHandle[KEY_TITLE] = ""
        savedStateHandle[KEY_DESCRIPTION] = ""
        savedStateHandle[KEY_CATEGORY_ID] = null
        savedStateHandle[KEY_ZONE_ID] = null
        savedStateHandle[KEY_PRIORITY] = IncidentPriority.MEDIA.name
        savedStateHandle[KEY_LATITUDE] = null
        savedStateHandle[KEY_LONGITUDE] = null
        savedStateHandle[KEY_INITIAL_LATITUDE] = null
        savedStateHandle[KEY_INITIAL_LONGITUDE] = null
        savedStateHandle[KEY_DRAFT_PHOTO_PATH] = null
    }

    private fun mapImageStorageError(error: ImageStorageError): AppError = when (error) {
        ImageStorageError.SOURCE_UNREADABLE -> AppError.PHOTO_SOURCE_UNREADABLE
        ImageStorageError.UNSUPPORTED_OR_CORRUPTED_IMAGE -> AppError.PHOTO_UNSUPPORTED_OR_CORRUPTED
        ImageStorageError.DRAFT_FILE_MISSING -> AppError.PHOTO_DRAFT_MISSING
        ImageStorageError.STORAGE_WRITE_FAILED -> AppError.PHOTO_STORAGE_FAILED
    }

    private fun applyRepositoryError(current: FormDraftState, error: AppError): FormDraftState =
        when (error) {
            AppError.INVALID_TITLE_LENGTH -> current.copy(titleError = error)
            AppError.INVALID_DESCRIPTION_LENGTH -> current.copy(descriptionError = error)
            AppError.INVALID_COORDINATES -> current.copy(locationError = error)
            else -> current.copy(generalError = error)
        }

    private data class SessionAndCatalog(
        val isSessionVerified: Boolean,
        val session: UserSession?,
        val isCatalogLoaded: Boolean,
        val categories: List<Category>,
        val zones: List<Zone>
    )

    private data class FormDraftState(
        val title: String = "",
        val description: String = "",
        val selectedCategoryId: Long? = null,
        val selectedZoneId: Long? = null,
        val selectedPriority: IncidentPriority = IncidentPriority.MEDIA,
        val latitude: Double? = null,
        val longitude: Double? = null,
        val draftPhotoPath: String? = null,
        val isProcessingPhoto: Boolean = false,
        val isSaving: Boolean = false,
        val titleError: AppError? = null,
        val descriptionError: AppError? = null,
        val categoryError: AppError? = null,
        val zoneError: AppError? = null,
        val locationError: AppError? = null,
        val photoError: AppError? = null,
        val generalError: AppError? = null,
        val savedResult: SavedIncidentResult? = null
    ) {
        val hasAnyError: Boolean
            get() = titleError != null ||
                descriptionError != null ||
                categoryError != null ||
                zoneError != null ||
                locationError != null ||
                photoError != null ||
                generalError != null
    }

    companion object {
        private const val KEY_HAS_ACTIVE_DRAFT = "draft_has_active"
        private const val KEY_TITLE = "draft_title"
        private const val KEY_DESCRIPTION = "draft_description"
        private const val KEY_CATEGORY_ID = "draft_category_id"
        private const val KEY_ZONE_ID = "draft_zone_id"
        private const val KEY_PRIORITY = "draft_priority"
        private const val KEY_LATITUDE = "draft_latitude"
        private const val KEY_LONGITUDE = "draft_longitude"
        private const val KEY_INITIAL_LATITUDE = "draft_initial_latitude"
        private const val KEY_INITIAL_LONGITUDE = "draft_initial_longitude"
        private const val KEY_DRAFT_PHOTO_PATH = "draft_photo_path"
    }
}
