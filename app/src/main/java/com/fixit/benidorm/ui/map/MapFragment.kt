package com.fixit.benidorm.ui.map

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.fixit.benidorm.BuildConfig
import com.fixit.benidorm.FixItApplication
import com.fixit.benidorm.R
import com.fixit.benidorm.data.local.relation.IncidentWithSummary
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.databinding.FragmentMapBinding
import com.fixit.benidorm.ui.AppViewModelProvider
import com.fixit.benidorm.ui.home.HomeViewModel
import com.fixit.benidorm.ui.incident.CreateIncidentViewModel
import com.fixit.benidorm.ui.incident.IncidentVisuals
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumMap
import java.util.Locale

class MapFragment : Fragment(), OnMapReadyCallback {
    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MapViewModel by activityViewModels { AppViewModelProvider.Factory }
    private val homeViewModel: HomeViewModel by activityViewModels { AppViewModelProvider.Factory }
    private val createIncidentViewModel: CreateIncidentViewModel by activityViewModels {
        AppViewModelProvider.Factory
    }

    private var googleMap: GoogleMap? = null
    private var temporarySelectionMarker: Marker? = null
    private var tempMarkerDescriptor: BitmapDescriptor? = null

    private val savedIncidentMarkers = mutableMapOf<Long, Marker>()
    private val savedIncidentMarkerStatuses = mutableMapOf<Long, IncidentStatus>()
    private val savedMarkerDescriptors =
        EnumMap<IncidentStatus, BitmapDescriptor>(IncidentStatus::class.java)

    private val dateFormatter = SimpleDateFormat("dd/MM/yyyy", Locale("es", "ES"))

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            val state = viewModel.uiState.value
            when {
                state.isRelocatingForDraft -> handleCancelRelocationAndReturnToForm()
                state.selectedPoint != null || state.isSelectionModeActive ->
                    viewModel.cancelLocationSelection()
                state.selectedSavedIncident != null ->
                    viewModel.clearSelectedSavedIncident()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            backPressedCallback
        )

        binding.cardMissingApiKey.isVisible = !BuildConfig.HAS_MAPS_API_KEY

        setupClickListeners()

        val mapFragment = childFragmentManager
            .findFragmentById(R.id.mapFragmentContainer) as? SupportMapFragment
        mapFragment?.getMapAsync(this)

        observeUiState()
    }

    private fun setupClickListeners() {
        binding.chipRecenterBenidorm.setOnClickListener {
            val target = viewModel.resetCameraToBenidorm()
            googleMap?.animateCamera(CameraUpdateFactory.newCameraPosition(target))
        }

        binding.buttonGoToList.setOnClickListener {
            val bottomNav = activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)
            if (bottomNav != null) {
                bottomNav.selectedItemId = R.id.homeFragment
            } else if (findNavController().currentDestination?.id == R.id.mapFragment) {
                findNavController().navigate(R.id.homeFragment)
            }
        }

        binding.fabStartMapReport.setOnClickListener {
            viewModel.startLocationSelectionMode()
        }

        binding.buttonCancelSelectionMode.setOnClickListener {
            viewModel.cancelLocationSelection()
        }

        binding.buttonCancelSelection.setOnClickListener {
            if (viewModel.uiState.value.isRelocatingForDraft) {
                handleCancelRelocationAndReturnToForm()
            } else {
                viewModel.cancelLocationSelection()
            }
        }

        binding.buttonCloseSavedIncidentSummary.setOnClickListener {
            viewModel.clearSelectedSavedIncident()
        }

        binding.buttonReportHere.setOnClickListener {
            val confirmedPoint = viewModel.confirmSelectedPointForReport() ?: return@setOnClickListener
            createIncidentViewModel.setConfirmedLocation(
                confirmedPoint.latitude,
                confirmedPoint.longitude
            )
            navigateToCreateIncidentForm(confirmedPoint)
        }
    }

    private fun handleCancelRelocationAndReturnToForm() {
        val restoredPoint = viewModel.cancelRelocationAndRestorePreviousPoint()
        if (restoredPoint != null) {
            createIncidentViewModel.setConfirmedLocation(
                restoredPoint.latitude,
                restoredPoint.longitude
            )
            navigateToCreateIncidentForm(restoredPoint)
        } else {
            viewModel.cancelLocationSelection()
        }
    }

    private fun navigateToCreateIncidentForm(point: SelectedMapPoint) {
        val navController = findNavController()

        if (navController.currentDestination?.id != R.id.mapFragment) return

        val action = MapFragmentDirections.actionMapFragmentToCreateIncidentFragment(
            initialLatitude = point.latitude.toString(),
            initialLongitude = point.longitude.toString()
        )
        navController.navigate(action)
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map

        map.mapType = GoogleMap.MAP_TYPE_NORMAL
        map.isTrafficEnabled = false
        map.isBuildingsEnabled = false
        map.isIndoorEnabled = false

        map.uiSettings.apply {
            isZoomControlsEnabled = true
            isZoomGesturesEnabled = true
            isScrollGesturesEnabled = true
            isRotateGesturesEnabled = true
            isTiltGesturesEnabled = false
            isCompassEnabled = true
            isMapToolbarEnabled = false
            isMyLocationButtonEnabled = false
        }

        applyCleanBenidormMapStyle(map)

        map.moveCamera(CameraUpdateFactory.newCameraPosition(viewModel.currentCameraPosition))

        map.setOnCameraIdleListener {
            viewModel.saveCameraPosition(map.cameraPosition)
        }

        map.setOnMapClickListener { latLng ->
            val currentState = viewModel.uiState.value
            if (currentState.canReportIncidents) {
                viewModel.selectPointOnMap(latLng)
            } else if (currentState.selectedSavedIncident != null) {
                viewModel.clearSelectedSavedIncident()
            }
        }

        map.setOnMarkerDragListener(object : GoogleMap.OnMarkerDragListener {
            override fun onMarkerDragStart(marker: Marker) = Unit
            override fun onMarkerDrag(marker: Marker) = Unit
            override fun onMarkerDragEnd(marker: Marker) {
                if (marker.tag == TEMP_SELECTION_MARKER_TAG) {
                    viewModel.selectPointOnMap(marker.position)
                }
            }
        })

        map.setOnMarkerClickListener { marker ->
            when (val tag = marker.tag) {
                is Long -> {
                    viewModel.selectSavedIncident(tag)
                    true
                }

                TEMP_SELECTION_MARKER_TAG -> true
                else -> false
            }
        }

        val currentState = viewModel.uiState.value
        syncSavedIncidentMarkers(currentState.mapIncidents)
        syncTemporaryMarkerAndPanels(currentState)
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    if (!state.isSessionVerified) return@collect

                    if (state.session == null) {
                        if (findNavController().currentDestination?.id == R.id.mapFragment) {
                            findNavController().navigate(R.id.action_mapFragment_to_loginFragment)
                        }
                        return@collect
                    }

                    backPressedCallback.isEnabled =
                        state.isRelocatingForDraft ||
                            state.selectedPoint != null ||
                            state.isSelectionModeActive ||
                            state.selectedSavedIncident != null

                    syncSavedIncidentMarkers(state.mapIncidents)
                    syncTemporaryMarkerAndPanels(state)

                    state.postSaveEvent?.let(::handlePostSaveEvent)
                }
            }
        }
    }

    private fun handlePostSaveEvent(event: MapPostSaveEvent) {
        viewModel.consumePostSaveEvent()

        val targetCamera = CameraPosition.fromLatLngZoom(
            event.location,
            maxOf(
                googleMap?.cameraPosition?.zoom ?: MapViewModel.FOCUSED_INCIDENT_ZOOM,
                MapViewModel.FOCUSED_INCIDENT_ZOOM
            )
        )
        googleMap?.animateCamera(CameraUpdateFactory.newCameraPosition(targetCamera))

        val currentBinding = _binding ?: return
        when (event) {
            is MapPostSaveEvent.SavedVisible -> {
                Snackbar.make(
                    currentBinding.root,
                    R.string.map_incident_saved_confirmation,
                    Snackbar.LENGTH_SHORT
                ).show()
            }

            is MapPostSaveEvent.SavedHiddenByFilter -> {
                val filterLabel = getString(IncidentVisuals.resolveStatusStyle(event.activeFilter).textRes)
                Snackbar.make(
                    currentBinding.root,
                    getString(R.string.map_incident_saved_hidden_by_filter, filterLabel),
                    Snackbar.LENGTH_LONG
                ).setAction(R.string.map_action_clear_filter_and_show) {
                    homeViewModel.setStatusFilter(null)
                    viewModel.clearFilterAndFocusIncident(event.incidentId, event.location)
                    googleMap?.animateCamera(
                        CameraUpdateFactory.newCameraPosition(viewModel.currentCameraPosition)
                    )
                }.show()
            }
        }
    }

    private fun syncSavedIncidentMarkers(incidents: List<IncidentWithSummary>) {
        val map = googleMap ?: return

        val validIncidentsById = incidents.associateBy { it.incident.incidentId }

        val iterator = savedIncidentMarkers.entries.iterator()
        while (iterator.hasNext()) {
            val (incidentId, marker) = iterator.next()
            if (incidentId !in validIncidentsById) {
                marker.remove()
                iterator.remove()
                savedIncidentMarkerStatuses.remove(incidentId)
            }
        }

        for (item in incidents) {
            val incident = item.incident
            val lat = incident.latitude ?: continue
            val lng = incident.longitude ?: continue
            val targetLatLng = LatLng(lat, lng)
            val id = incident.incidentId
            val descriptor = getOrCreateSavedMarkerDescriptor(incident.status)

            val existingMarker = savedIncidentMarkers[id]
            if (existingMarker == null) {
                val added = map.addMarker(
                    MarkerOptions()
                        .position(targetLatLng)
                        .draggable(false)
                        .anchor(
                            IncidentVisuals.SAVED_MARKER_ANCHOR_U,
                            IncidentVisuals.SAVED_MARKER_ANCHOR_V
                        )
                        .icon(descriptor)
                )
                if (added != null) {
                    added.tag = id
                    savedIncidentMarkers[id] = added
                    savedIncidentMarkerStatuses[id] = incident.status
                }
            } else {
                if (existingMarker.position != targetLatLng) {
                    existingMarker.position = targetLatLng
                }
                if (savedIncidentMarkerStatuses[id] != incident.status) {
                    existingMarker.setIcon(descriptor)
                    savedIncidentMarkerStatuses[id] = incident.status
                }
            }
        }
    }

    private fun syncTemporaryMarkerAndPanels(state: MapUiState) {
        val currentBinding = _binding ?: return
        val point = state.selectedPoint
        val canReport = state.canReportIncidents
        val savedSummary = state.selectedSavedIncident

        val showTempSelectionSheet = canReport && point != null
        val showSavedIncidentSheet = !showTempSelectionSheet && savedSummary != null

        currentBinding.cardSelectionModeBanner.isVisible =
            canReport && state.isSelectionModeActive && point == null && savedSummary == null

        currentBinding.fabStartMapReport.isVisible =
            canReport && !state.isSelectionModeActive && point == null && savedSummary == null

        currentBinding.cardSelectedLocationSheet.isVisible = showTempSelectionSheet
        currentBinding.cardSavedIncidentSummarySheet.isVisible = showSavedIncidentSheet

        if (point != null && canReport) {
            currentBinding.textSelectedLocationTitle.setText(
                if (state.isRelocatingForDraft) R.string.map_relocating_location_title
                else R.string.map_selected_location_title
            )
            currentBinding.textSelectedAdjustHint.setText(
                if (state.isRelocatingForDraft) R.string.map_relocating_adjust_hint
                else R.string.map_selected_adjust_hint
            )
            currentBinding.buttonCancelSelection.setText(
                if (state.isRelocatingForDraft) R.string.map_action_cancel_relocation
                else R.string.map_action_cancel_selection
            )
            currentBinding.buttonReportHere.setText(
                if (state.isRelocatingForDraft) R.string.map_action_confirm_new_location
                else R.string.map_action_report_here
            )
            currentBinding.textSelectedCoordinates.text = String.format(
                Locale.US,
                getString(R.string.map_selected_coordinates_format),
                point.latitude,
                point.longitude
            )
            updateOrPlaceTemporaryMarker(point)
            applyBottomMapPaddingForView(currentBinding.cardSelectedLocationSheet)
        } else {
            removeTemporaryMarker()
            when {
                savedSummary != null -> {
                    bindSavedIncidentSummaryCard(savedSummary)
                    applyBottomMapPaddingForView(currentBinding.cardSavedIncidentSummarySheet)
                }

                currentBinding.fabStartMapReport.isVisible -> {
                    applyBottomMapPaddingForView(currentBinding.fabStartMapReport)
                }

                else -> {
                    googleMap?.setPadding(0, 0, 0, 0)
                }
            }
        }
    }

    private fun bindSavedIncidentSummaryCard(item: IncidentWithSummary) {
        val currentBinding = _binding ?: return
        val context = requireContext()
        val incident = item.incident

        currentBinding.textSavedIncidentTitle.text = incident.title
        currentBinding.textSavedIncidentCategoryZone.text = getString(
            R.string.incident_category_zone_format,
            item.category.name,
            item.zone.name,
            item.zone.postalCode
        )
        currentBinding.textSavedIncidentDescription.text = incident.description
        currentBinding.textSavedIncidentDate.text = dateFormatter.format(Date(incident.creationDate))

        currentBinding.imageSavedIncidentCategoryIcon.setImageResource(
            IncidentVisuals.UNIFIED_INCIDENT_ICON_RES
        )
        currentBinding.imageSavedIncidentCategoryIcon.contentDescription = null

        val photoPath = item.primaryPhotoPath
        if (photoPath != null) {
            currentBinding.imageSavedIncidentCategoryIcon.isVisible = false
            currentBinding.imageSavedIncidentThumbnail.isVisible = true
            currentBinding.imageSavedIncidentThumbnail.setImageBitmap(null)
            viewLifecycleOwner.lifecycleScope.launch {
                val bitmap = (requireContext().applicationContext as FixItApplication)
                    .container.imageStorageManager.loadThumbnailBitmap(photoPath, 200)
                if (_binding != null && item.primaryPhotoPath == photoPath) {
                    if (bitmap != null) {
                        currentBinding.imageSavedIncidentThumbnail.setImageBitmap(bitmap)
                    } else {
                        currentBinding.imageSavedIncidentThumbnail.isVisible = false
                        currentBinding.imageSavedIncidentCategoryIcon.isVisible = true
                    }
                }
            }
        } else {
            currentBinding.imageSavedIncidentThumbnail.setImageBitmap(null)
            currentBinding.imageSavedIncidentThumbnail.isVisible = false
            currentBinding.imageSavedIncidentCategoryIcon.isVisible = true
        }

        val statusStyle = IncidentVisuals.resolveStatusStyle(incident.status)
        val statusLabel = getString(statusStyle.textRes)
        currentBinding.chipSavedIncidentStatus.text =
            getString(R.string.status_badge_format, statusLabel)
        currentBinding.chipSavedIncidentStatus.chipBackgroundColor =
            ColorStateList.valueOf(ContextCompat.getColor(context, statusStyle.backgroundRes))
        currentBinding.chipSavedIncidentStatus.setTextColor(
            ContextCompat.getColor(context, statusStyle.textColorRes)
        )

        val priorityStyle = IncidentVisuals.resolvePriorityStyle(incident.priority)
        currentBinding.chipSavedIncidentPriority.setText(priorityStyle.textRes)
        currentBinding.chipSavedIncidentPriority.chipBackgroundColor =
            ColorStateList.valueOf(ContextCompat.getColor(context, priorityStyle.backgroundRes))
        currentBinding.chipSavedIncidentPriority.setTextColor(
            ContextCompat.getColor(context, priorityStyle.textColorRes)
        )
    }

    private fun applyBottomMapPaddingForView(bottomOverlay: View) {
        val currentBinding = _binding ?: return
        bottomOverlay.doOnLayout { sheet ->
            val rawPadding = sheet.height +
                resources.getDimensionPixelSize(R.dimen.spacing_lg)
            val maxAllowedPadding =
                (currentBinding.mapFragmentContainer.height * 0.45f).toInt().coerceAtLeast(0)
            val bottomPadding = if (maxAllowedPadding > 0) {
                rawPadding.coerceAtMost(maxAllowedPadding)
            } else {
                rawPadding
            }
            googleMap?.setPadding(0, 0, 0, bottomPadding)
        }
    }

    private fun updateOrPlaceTemporaryMarker(point: SelectedMapPoint) {
        val map = googleMap ?: return
        val targetLatLng = point.toLatLng()
        val existingMarker = temporarySelectionMarker

        if (existingMarker == null) {
            val descriptor = tempMarkerDescriptor ?: createTempMarkerDescriptor().also {
                tempMarkerDescriptor = it
            }
            val marker = map.addMarker(
                MarkerOptions()
                    .position(targetLatLng)
                    .draggable(true)
                    .anchor(0.5f, 0.92f)
                    .zIndex(10f)
                    .icon(descriptor)
            )
            marker?.tag = TEMP_SELECTION_MARKER_TAG
            temporarySelectionMarker = marker
        } else {
            existingMarker.position = targetLatLng
        }
    }

    private fun removeTemporaryMarker() {
        temporarySelectionMarker?.remove()
        temporarySelectionMarker = null
    }

    private fun createTempMarkerDescriptor(): BitmapDescriptor {
        val drawable = ContextCompat.getDrawable(
            requireContext(),
            R.drawable.ic_marker_temp_selection
        ) ?: return BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE)

        val width = drawable.intrinsicWidth.coerceAtLeast(1)
        val height = drawable.intrinsicHeight.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }

    private fun getOrCreateSavedMarkerDescriptor(status: IncidentStatus): BitmapDescriptor =
        savedMarkerDescriptors.getOrPut(status) {
            IncidentVisuals.createSavedIncidentMarkerDescriptor(requireContext(), status)
        }

    private fun applyCleanBenidormMapStyle(map: GoogleMap) {
        val isNightMode =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val styleRes = if (isNightMode) {
            R.raw.map_style_benidorm_night
        } else {
            R.raw.map_style_benidorm_clean
        }
        runCatching {
            map.setMapStyle(MapStyleOptions.loadRawResourceStyle(requireContext(), styleRes))
        }
    }

    override fun onPause() {
        googleMap?.cameraPosition?.let(viewModel::saveCameraPosition)
        super.onPause()
    }

    override fun onDestroyView() {
        googleMap?.let { map ->
            viewModel.saveCameraPosition(map.cameraPosition)
            map.setOnCameraIdleListener(null)
            map.setOnMapClickListener(null)
            map.setOnMarkerDragListener(null)
            map.setOnMarkerClickListener(null)
        }
        removeTemporaryMarker()
        savedIncidentMarkers.values.forEach { it.remove() }
        savedIncidentMarkers.clear()
        savedIncidentMarkerStatuses.clear()
        googleMap = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val TEMP_SELECTION_MARKER_TAG = "TEMP_SELECTION_MARKER"
    }
}
