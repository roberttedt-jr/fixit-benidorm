package com.fixit.benidorm.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fixit.benidorm.FixItApplication
import com.fixit.benidorm.ui.auth.AuthViewModel
import com.fixit.benidorm.ui.home.HomeViewModel
import com.fixit.benidorm.ui.incident.CreateIncidentViewModel
import com.fixit.benidorm.ui.map.MapViewModel

object AppViewModelProvider {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val container = fixItApplication().container
            AuthViewModel(
                userRepository = container.userRepository,
                sessionManager = container.sessionManager
            )
        }

        initializer {
            val container = fixItApplication().container
            MapViewModel(
                sessionManager = container.sessionManager,
                incidentRepository = container.incidentRepository
            )
        }

        initializer {
            val container = fixItApplication().container
            HomeViewModel(
                sessionManager = container.sessionManager,
                incidentRepository = container.incidentRepository,
                statisticsRepository = container.statisticsRepository
            )
        }

        initializer {
            val container = fixItApplication().container
            CreateIncidentViewModel(
                savedStateHandle = createSavedStateHandle(),
                sessionManager = container.sessionManager,
                incidentRepository = container.incidentRepository,
                categoryRepository = container.categoryRepository,
                zoneRepository = container.zoneRepository,
                imageStorageManager = container.imageStorageManager
            )
        }
    }
}

private fun CreationExtras.fixItApplication(): FixItApplication =
    this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as FixItApplication
