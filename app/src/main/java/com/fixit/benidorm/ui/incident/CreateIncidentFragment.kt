package com.fixit.benidorm.ui.incident

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.fixit.benidorm.FixItApplication
import com.fixit.benidorm.R
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.data.local.entity.Category
import com.fixit.benidorm.data.local.entity.Zone
import com.fixit.benidorm.data.model.IncidentPriority
import com.fixit.benidorm.data.model.UserRole
import com.fixit.benidorm.databinding.FragmentCreateIncidentBinding
import com.fixit.benidorm.ui.AppViewModelProvider
import com.fixit.benidorm.ui.map.MapViewModel
import com.fixit.benidorm.ui.map.SelectedMapPoint
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.util.Locale

class CreateIncidentFragment : Fragment() {
    private var _binding: FragmentCreateIncidentBinding? = null
    private val binding get() = _binding!!

    private val args: CreateIncidentFragmentArgs by navArgs()

    private val viewModel: CreateIncidentViewModel by activityViewModels { AppViewModelProvider.Factory }
    private val mapViewModel: MapViewModel by activityViewModels { AppViewModelProvider.Factory }

    private var displayedCategories: List<Category> = emptyList()
    private var displayedZones: List<Zone> = emptyList()
    private var currentLoadedDraftPhotoPath: String? = null

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onPhotoPicked(uri)
        }
    }

    private val backPressedCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            handleDiscardAttempt()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCreateIncidentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            backPressedCallback
        )

        val argLat = args.initialLatitude.toDoubleOrNull()
        val argLng = args.initialLongitude.toDoubleOrNull()
        viewModel.ensureLocationInitializedFromArgs(argLat, argLng)

        setupFormListeners()
        observeUiState()
    }

    override fun onResume() {
        super.onResume()
        viewModel.verifyActiveDraftPhotoExists()
    }

    private fun setupFormListeners() {
        binding.editTitle.doAfterTextChanged { editable ->
            viewModel.onTitleChanged(editable?.toString().orEmpty())
        }

        binding.editDescription.doAfterTextChanged { editable ->
            viewModel.onDescriptionChanged(editable?.toString().orEmpty())
        }

        binding.autoCompleteCategory.setOnItemClickListener { _, _, position, _ ->
            displayedCategories.getOrNull(position)?.let { category ->
                viewModel.onCategorySelected(category.categoryId)
            }
        }

        binding.autoCompleteZone.setOnItemClickListener { _, _, position, _ ->
            displayedZones.getOrNull(position)?.let { zone ->
                viewModel.onZoneSelected(zone.zoneId)
            }
        }

        binding.chipGroupPriority.setOnCheckedStateChangeListener { _, checkedIds ->
            val priority = when (checkedIds.firstOrNull()) {
                R.id.chipPriorityLow -> IncidentPriority.BAJA
                R.id.chipPriorityHigh -> IncidentPriority.ALTA
                else -> IncidentPriority.MEDIA
            }
            if (viewModel.uiState.value.selectedPriority != priority) {
                viewModel.onPrioritySelected(priority)
            }
        }

        binding.buttonAddPhoto.setOnClickListener {
            launchPhotoPicker()
        }

        binding.buttonChangePhoto.setOnClickListener {
            launchPhotoPicker()
        }

        binding.buttonRemovePhoto.setOnClickListener {
            viewModel.removeDraftPhoto()
        }

        binding.buttonChangeLocation.setOnClickListener {
            val state = viewModel.uiState.value
            if (state.status == CreateIncidentFormStatus.SAVING) return@setOnClickListener

            val lat = state.latitude
            val lng = state.longitude
            if (lat != null && lng != null) {
                mapViewModel.startRelocatingDraftPoint(SelectedMapPoint(lat, lng))
            } else {
                mapViewModel.startLocationSelectionMode()
            }
            if (findNavController().currentDestination?.id == R.id.createIncidentFragment) {
                findNavController().popBackStack(R.id.mapFragment, false)
            }
        }

        binding.buttonSaveIncident.setOnClickListener {
            viewModel.submitIncident()
        }

        binding.buttonCancelIncident.setOnClickListener {
            handleDiscardAttempt()
        }
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    if (!state.isSessionVerified) return@collect

                    val session = state.session
                    if (session == null) {
                        if (findNavController().currentDestination?.id == R.id.createIncidentFragment) {
                            findNavController().navigate(R.id.action_createIncidentFragment_to_loginFragment)
                        }
                        return@collect
                    }

                    if (session.role != UserRole.VECINO) {
                        viewModel.clearDraft()
                        mapViewModel.cancelLocationSelection()
                        if (findNavController().currentDestination?.id == R.id.createIncidentFragment) {
                            findNavController().popBackStack(R.id.mapFragment, false)
                        }
                        return@collect
                    }

                    val savedResult = state.savedResult
                    if (state.status == CreateIncidentFormStatus.SAVED && savedResult != null) {
                        viewModel.consumeSavedResult()
                        mapViewModel.onIncidentCreated(
                            incidentId = savedResult.incidentId,
                            latitude = savedResult.latitude,
                            longitude = savedResult.longitude
                        )
                        if (findNavController().currentDestination?.id == R.id.createIncidentFragment) {
                            findNavController().popBackStack(R.id.mapFragment, false)
                        }
                        return@collect
                    }

                    bindState(state)
                }
            }
        }
    }

    private fun bindState(state: CreateIncidentUiState) {
        val isSaving = state.status == CreateIncidentFormStatus.SAVING
        val isLoading = state.status == CreateIncidentFormStatus.LOADING

        binding.progressLoadingCatalog.isVisible = isLoading
        binding.progressSavingIncident.isVisible = isSaving
        binding.cardMissingCatalogWarning.isVisible = state.isMissingCatalogData

        val lat = state.latitude
        val lng = state.longitude
        if (lat != null && lng != null) {
            binding.textCoordinatesSummary.text = String.format(
                Locale.US,
                getString(R.string.map_selected_coordinates_format),
                lat,
                lng
            )
        } else {
            binding.textCoordinatesSummary.setText(R.string.error_invalid_coordinates)
        }

        binding.textLocationError.isVisible = state.locationError != null
        if (state.locationError != null) {
            binding.textLocationError.setText(R.string.error_invalid_coordinates)
        }

        if (binding.editTitle.text?.toString().orEmpty() != state.title) {
            binding.editTitle.setText(state.title)
            binding.editTitle.setSelection(state.title.length)
        }
        if (binding.editDescription.text?.toString().orEmpty() != state.description) {
            binding.editDescription.setText(state.description)
            binding.editDescription.setSelection(state.description.length)
        }

        if (displayedCategories != state.categories) {
            displayedCategories = state.categories
            val labels = state.categories.map { it.name }
            binding.autoCompleteCategory.setAdapter(
                ArrayAdapter(requireContext(), R.layout.item_dropdown_option, labels)
            )
        }
        val selectedCategoryName = state.selectedCategoryId?.let { id ->
            state.categories.firstOrNull { it.categoryId == id }?.name
        }.orEmpty()
        if (binding.autoCompleteCategory.text?.toString().orEmpty() != selectedCategoryName) {
            binding.autoCompleteCategory.setText(selectedCategoryName, false)
        }

        if (displayedZones != state.zones) {
            displayedZones = state.zones
            val labels = state.zones.map { zone -> formatZoneLabel(zone) }
            binding.autoCompleteZone.setAdapter(
                ArrayAdapter(requireContext(), R.layout.item_dropdown_option, labels)
            )
        }
        val selectedZoneLabel = state.selectedZoneId?.let { id ->
            state.zones.firstOrNull { it.zoneId == id }?.let(::formatZoneLabel)
        }.orEmpty()
        if (binding.autoCompleteZone.text?.toString().orEmpty() != selectedZoneLabel) {
            binding.autoCompleteZone.setText(selectedZoneLabel, false)
        }

        val expectedPriorityChipId = when (state.selectedPriority) {
            IncidentPriority.BAJA -> R.id.chipPriorityLow
            IncidentPriority.MEDIA -> R.id.chipPriorityMedium
            IncidentPriority.ALTA -> R.id.chipPriorityHigh
        }
        if (binding.chipGroupPriority.checkedChipId != expectedPriorityChipId) {
            binding.chipGroupPriority.check(expectedPriorityChipId)
        }

        binding.inputLayoutTitle.error = when (state.titleError) {
            AppError.REQUIRED_FIELDS_MISSING -> getString(R.string.error_required_field)
            AppError.INVALID_TITLE_LENGTH -> getString(R.string.error_title_length)
            else -> null
        }

        binding.inputLayoutDescription.error = when (state.descriptionError) {
            AppError.REQUIRED_FIELDS_MISSING -> getString(R.string.error_required_field)
            AppError.INVALID_DESCRIPTION_LENGTH -> getString(R.string.error_description_length)
            else -> null
        }

        binding.inputLayoutCategory.error = when (state.categoryError) {
            AppError.REQUIRED_FIELDS_MISSING,
            AppError.INVALID_CATEGORY_OR_ZONE -> getString(R.string.error_select_category)
            else -> null
        }

        binding.inputLayoutZone.error = when (state.zoneError) {
            AppError.REQUIRED_FIELDS_MISSING,
            AppError.INVALID_CATEGORY_OR_ZONE -> getString(R.string.error_select_zone)
            else -> null
        }

        val generalErrorText = when (state.generalError) {
            AppError.INVALID_CATEGORY_OR_ZONE -> getString(R.string.error_missing_catalog_data)
            AppError.PERMISSION_DENIED -> getString(R.string.error_permission_neighbor_only)
            AppError.INVALID_COORDINATES -> getString(R.string.error_invalid_coordinates)
            null -> null
            else -> getString(R.string.error_generic)
        }
        binding.textGeneralError.isVisible = generalErrorText != null
        binding.textGeneralError.text = generalErrorText

        val photoPath = state.draftPhotoPath
        if (photoPath != null) {
            binding.cardPhotoPreview.isVisible = true
            binding.buttonAddPhoto.isVisible = false
            if (currentLoadedDraftPhotoPath != photoPath) {
                currentLoadedDraftPhotoPath = photoPath
                viewLifecycleOwner.lifecycleScope.launch {
                    val bitmap = (requireContext().applicationContext as FixItApplication)
                        .container.imageStorageManager.loadThumbnailBitmap(photoPath, 600)
                    if (_binding != null && currentLoadedDraftPhotoPath == photoPath) {
                        binding.imagePhotoPreview.setImageBitmap(bitmap)
                    }
                }
            }
        } else {
            currentLoadedDraftPhotoPath = null
            binding.cardPhotoPreview.isVisible = false
            binding.buttonAddPhoto.isVisible = true
            binding.imagePhotoPreview.setImageBitmap(null)
        }

        binding.progressProcessingPhoto.isVisible = state.isProcessingPhoto

        val photoErrorText = when (state.photoError) {
            AppError.PHOTO_SOURCE_UNREADABLE -> getString(R.string.error_photo_source_unreadable)
            AppError.PHOTO_UNSUPPORTED_OR_CORRUPTED -> getString(R.string.error_photo_unsupported_or_corrupted)
            AppError.PHOTO_STORAGE_FAILED -> getString(R.string.error_photo_storage_failed)
            AppError.PHOTO_DRAFT_MISSING -> getString(R.string.error_photo_draft_missing)
            else -> null
        }
        binding.textPhotoError.isVisible = photoErrorText != null
        binding.textPhotoError.text = photoErrorText

        val inputsEnabled = !isSaving && !isLoading
        val photoButtonsEnabled = inputsEnabled && !state.isProcessingPhoto
        binding.editTitle.isEnabled = inputsEnabled
        binding.editDescription.isEnabled = inputsEnabled
        binding.autoCompleteCategory.isEnabled = inputsEnabled
        binding.autoCompleteZone.isEnabled = inputsEnabled
        binding.chipPriorityLow.isEnabled = inputsEnabled
        binding.chipPriorityMedium.isEnabled = inputsEnabled
        binding.chipPriorityHigh.isEnabled = inputsEnabled
        binding.buttonAddPhoto.isEnabled = photoButtonsEnabled
        binding.buttonChangePhoto.isEnabled = photoButtonsEnabled
        binding.buttonRemovePhoto.isEnabled = photoButtonsEnabled
        binding.buttonChangeLocation.isEnabled = inputsEnabled
        binding.buttonCancelIncident.isEnabled = !isSaving

        binding.buttonSaveIncident.isEnabled = state.isSaveEnabled
        binding.buttonSaveIncident.setText(
            if (isSaving) R.string.create_incident_button_saving
            else R.string.create_incident_button_save
        )
    }

    private fun launchPhotoPicker() {
        if (viewModel.uiState.value.status == CreateIncidentFormStatus.SAVING ||
            viewModel.uiState.value.isProcessingPhoto
        ) return
        pickPhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun formatZoneLabel(zone: Zone): String =
        getString(R.string.create_incident_zone_option_format, zone.name, zone.postalCode)

    private fun handleDiscardAttempt() {
        if (viewModel.uiState.value.status == CreateIncidentFormStatus.SAVING) return

        if (viewModel.hasUnsavedChanges()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dialog_discard_draft_title)
                .setMessage(R.string.dialog_discard_draft_message)
                .setNegativeButton(R.string.dialog_discard_draft_keep, null)
                .setPositiveButton(R.string.dialog_discard_draft_confirm) { _, _ ->
                    discardDraftAndReturnToMap()
                }
                .show()
        } else {
            discardDraftAndReturnToMap()
        }
    }

    private fun discardDraftAndReturnToMap() {
        viewModel.clearDraft()
        mapViewModel.cancelLocationSelection()
        if (findNavController().currentDestination?.id == R.id.createIncidentFragment) {
            findNavController().popBackStack(R.id.mapFragment, false)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
