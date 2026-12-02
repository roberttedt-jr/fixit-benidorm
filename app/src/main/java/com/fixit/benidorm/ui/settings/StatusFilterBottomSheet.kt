package com.fixit.benidorm.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.activityViewModels
import com.fixit.benidorm.R
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.databinding.FragmentStatusFilterSheetBinding
import com.fixit.benidorm.ui.AppViewModelProvider
import com.fixit.benidorm.ui.home.HomeViewModel
import com.fixit.benidorm.ui.map.MapViewModel
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class StatusFilterBottomSheet : BottomSheetDialogFragment() {
    private var _binding: FragmentStatusFilterSheetBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels { AppViewModelProvider.Factory }
    private val mapViewModel: MapViewModel by activityViewModels { AppViewModelProvider.Factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStatusFilterSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val currentStatus = homeViewModel.uiState.value.selectedStatus
        val initialChipId = when (currentStatus) {
            IncidentStatus.PENDIENTE -> R.id.chipSheetStatusPending
            IncidentStatus.EN_REVISION -> R.id.chipSheetStatusInReview
            IncidentStatus.ASIGNADA -> R.id.chipSheetStatusAssigned
            IncidentStatus.EN_PROCESO -> R.id.chipSheetStatusInProgress
            IncidentStatus.RESUELTA -> R.id.chipSheetStatusResolved
            IncidentStatus.RECHAZADA -> R.id.chipSheetStatusRejected
            null -> R.id.chipSheetStatusAll
        }
        binding.chipGroupSheetStatus.check(initialChipId)

        binding.chipGroupSheetStatus.setOnCheckedStateChangeListener { _, checkedIds ->
            val newStatus = when (checkedIds.firstOrNull()) {
                R.id.chipSheetStatusPending -> IncidentStatus.PENDIENTE
                R.id.chipSheetStatusInReview -> IncidentStatus.EN_REVISION
                R.id.chipSheetStatusAssigned -> IncidentStatus.ASIGNADA
                R.id.chipSheetStatusInProgress -> IncidentStatus.EN_PROCESO
                R.id.chipSheetStatusResolved -> IncidentStatus.RESUELTA
                R.id.chipSheetStatusRejected -> IncidentStatus.RECHAZADA
                else -> null
            }
            homeViewModel.setStatusFilter(newStatus)
            mapViewModel.setStatusFilter(newStatus)
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "StatusFilterBottomSheet"
    }
}
