package com.fixit.benidorm.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.fixit.benidorm.R
import com.fixit.benidorm.data.model.IncidentStatistics
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.UserRole
import com.fixit.benidorm.databinding.FragmentHomeBinding
import com.fixit.benidorm.ui.AppViewModelProvider
import com.fixit.benidorm.ui.map.MapViewModel
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class HomeFragment : Fragment() {
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HomeViewModel by activityViewModels { AppViewModelProvider.Factory }
    private val mapViewModel: MapViewModel by activityViewModels { AppViewModelProvider.Factory }

    private val incidentAdapter = IncidentAdapter { selected ->
        Snackbar.make(
            binding.root,
            getString(R.string.upcoming_detail_incident_message, selected.incident.incidentId),
            Snackbar.LENGTH_SHORT
        ).show()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerIncidents.adapter = incidentAdapter
        setupFilterChips()
        setupFab()
        observeUiState()
    }

    private fun setupFilterChips() {
        binding.chipGroupStatusFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            val status = when (checkedIds.firstOrNull()) {
                R.id.chipStatusPending -> IncidentStatus.PENDIENTE
                R.id.chipStatusInReview -> IncidentStatus.EN_REVISION
                R.id.chipStatusAssigned -> IncidentStatus.ASIGNADA
                R.id.chipStatusInProgress -> IncidentStatus.EN_PROCESO
                R.id.chipStatusResolved -> IncidentStatus.RESUELTA
                R.id.chipStatusRejected -> IncidentStatus.RECHAZADA
                else -> null
            }
            if (viewModel.uiState.value.selectedStatus != status) {
                viewModel.setStatusFilter(status)
                mapViewModel.setStatusFilter(status)
            }
        }

        binding.buttonClearFilter.setOnClickListener {
            viewModel.setStatusFilter(null)
            mapViewModel.setStatusFilter(null)
        }
    }

    private fun setupFab() {
        binding.fabNewIncident.setOnClickListener {
            mapViewModel.startLocationSelectionMode()
            val bottomNav = activity?.findViewById<BottomNavigationView>(R.id.bottomNavigation)
            if (bottomNav != null) {
                bottomNav.selectedItemId = R.id.mapFragment
            } else if (findNavController().currentDestination?.id == R.id.homeFragment) {
                findNavController().navigate(R.id.mapFragment)
            }
        }
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    if (!state.isSessionVerified) return@collect

                    val session = state.session
                    if (session == null) {
                        if (findNavController().currentDestination?.id == R.id.homeFragment) {
                            findNavController().navigate(R.id.action_homeFragment_to_loginFragment)
                        }
                        return@collect
                    }

                    syncCheckedStatusChip(state.selectedStatus)

                    binding.textSectionTitle.setText(
                        when (session.role) {
                            UserRole.VECINO -> R.string.home_neighbor_section_title
                            UserRole.TECNICO -> R.string.home_technician_section_title
                            UserRole.ADMINISTRADOR -> R.string.home_admin_section_title
                        }
                    )
                    binding.fabNewIncident.isVisible = session.role == UserRole.VECINO
                    binding.cardAdminStats.isVisible =
                        session.role == UserRole.ADMINISTRADOR && state.statistics != null

                    state.statistics?.let(::bindAdminStatistics)

                    incidentAdapter.submitList(state.incidents)
                    binding.textIncidentsCount.text =
                        getString(R.string.home_incidents_count, state.incidents.size)

                    val isEmpty = state.incidents.isEmpty()
                    binding.layoutEmptyState.isVisible = isEmpty
                    if (isEmpty) {
                        val hasFilter = state.selectedStatus != null
                        binding.textEmptyState.setText(
                            if (hasFilter) R.string.home_empty_filtered_incidents
                            else R.string.home_empty_all_incidents
                        )
                        binding.buttonClearFilter.isVisible = hasFilter
                    }
                }
            }
        }
    }

    private fun syncCheckedStatusChip(selectedStatus: IncidentStatus?) {
        val expectedChipId = when (selectedStatus) {
            IncidentStatus.PENDIENTE -> R.id.chipStatusPending
            IncidentStatus.EN_REVISION -> R.id.chipStatusInReview
            IncidentStatus.ASIGNADA -> R.id.chipStatusAssigned
            IncidentStatus.EN_PROCESO -> R.id.chipStatusInProgress
            IncidentStatus.RESUELTA -> R.id.chipStatusResolved
            IncidentStatus.RECHAZADA -> R.id.chipStatusRejected
            null -> R.id.chipStatusAll
        }
        if (binding.chipGroupStatusFilter.checkedChipId != expectedChipId) {
            binding.chipGroupStatusFilter.check(expectedChipId)
        }
    }

    private fun bindAdminStatistics(stats: IncidentStatistics) {
        val resolved = stats.byStatus.firstOrNull { it.status == IncidentStatus.RESUELTA }?.total ?: 0
        val rejected = stats.byStatus.firstOrNull { it.status == IncidentStatus.RECHAZADA }?.total ?: 0
        val active = (stats.total - resolved - rejected).coerceAtLeast(0)

        binding.textStatTotalValue.text = stats.total.toString()
        binding.textStatResolvedValue.text = resolved.toString()
        binding.textStatActiveValue.text = active.toString()

        val avgMillis = stats.averageResolutionMillis
        binding.textStatAvgValue.text = if (avgMillis != null) {
            val days = avgMillis.toDouble() / TimeUnit.DAYS.toMillis(1).toDouble()
            getString(R.string.stats_avg_days_value, days)
        } else {
            getString(R.string.stats_avg_none)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
