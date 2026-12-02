package com.fixit.benidorm.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.local.relation.IncidentWithSummary
import com.fixit.benidorm.data.model.IncidentFilter
import com.fixit.benidorm.data.model.IncidentStatistics
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.data.model.UserRole
import com.fixit.benidorm.data.repository.IncidentRepository
import com.fixit.benidorm.data.repository.StatisticsRepository
import com.fixit.benidorm.data.session.SessionManager
import com.fixit.benidorm.data.session.UserSession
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

data class HomeUiState(
    val isSessionVerified: Boolean = false,
    val session: UserSession? = null,
    val selectedStatus: IncidentStatus? = null,
    val incidents: List<IncidentWithSummary> = emptyList(),
    val statistics: IncidentStatistics? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val sessionManager: SessionManager,
    private val incidentRepository: IncidentRepository,
    statisticsRepository: StatisticsRepository
) : ViewModel() {
    private val isSessionVerified = MutableStateFlow(false)
    private val selectedStatus = MutableStateFlow<IncidentStatus?>(null)

    init {
        viewModelScope.launch {
            sessionManager.restoreSessionFromDatabase()
            isSessionVerified.value = true
        }
    }

    private val incidentsFlow = combine(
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
                    is AppResult.Success -> result.data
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

    val uiState: StateFlow<HomeUiState> = combine(
        isSessionVerified,
        sessionManager.currentSession,
        selectedStatus,
        incidentsFlow,
        statisticsRepository.observeStatistics()
    ) { verified, session, statusFilter, incidents, stats ->
        HomeUiState(
            isSessionVerified = verified,
            session = session,
            selectedStatus = statusFilter,
            incidents = incidents,
            statistics = if (session?.role == UserRole.ADMINISTRADOR) stats else null
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(session = sessionManager.currentSession.value)
    )

    fun setStatusFilter(status: IncidentStatus?) {
        selectedStatus.value = status
    }
}
