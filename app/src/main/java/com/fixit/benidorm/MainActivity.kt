package com.fixit.benidorm

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.fixit.benidorm.data.model.IncidentStatus
import com.fixit.benidorm.databinding.ActivityMainBinding
import com.fixit.benidorm.ui.AppViewModelProvider
import com.fixit.benidorm.ui.home.HomeViewModel
import com.fixit.benidorm.ui.map.MapViewModel
import com.fixit.benidorm.ui.settings.AccountSettingsBottomSheet
import com.fixit.benidorm.ui.settings.StatusFilterBottomSheet
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController

    private val homeViewModel: HomeViewModel by viewModels { AppViewModelProvider.Factory }
    private val mapViewModel: MapViewModel by viewModels { AppViewModelProvider.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        updateStatusBarIconsForCurrentTheme()
        setupWindowInsets()

        val sessionManager = (application as FixItApplication).container.sessionManager

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment
        navController = navHostFragment.navController

        binding.bottomNavigation.setupWithNavController(navController)

        binding.buttonHeaderBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.chipHeaderFilters.setOnClickListener {
            if (supportFragmentManager.findFragmentByTag(StatusFilterBottomSheet.TAG) == null) {
                StatusFilterBottomSheet().show(supportFragmentManager, StatusFilterBottomSheet.TAG)
            }
        }

        binding.chipHeaderAccount.setOnClickListener {
            if (supportFragmentManager.findFragmentByTag(AccountSettingsBottomSheet.TAG) == null) {
                AccountSettingsBottomSheet().show(supportFragmentManager, AccountSettingsBottomSheet.TAG)
            }
        }

        navController.addOnDestinationChangedListener { _, destination, _ ->
            val isAuthScreen = destination.id == R.id.loginFragment ||
                destination.id == R.id.registerFragment
            val isFormScreen = destination.id == R.id.createIncidentFragment
            val showHeaderBack = destination.id == R.id.registerFragment || isFormScreen

            binding.bottomNavigation.isVisible = !isAuthScreen && !isFormScreen
            binding.chipHeaderFilters.isVisible = !isAuthScreen && !isFormScreen
            binding.buttonHeaderBack.isVisible = showHeaderBack
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    sessionManager.currentSession.collect { session ->
                        if (session != null) {
                            val firstName = session.name.trim().substringBefore(" ")
                            binding.chipHeaderAccount.text = firstName
                        } else {
                            binding.chipHeaderAccount.setText(R.string.header_action_appearance)
                        }
                    }
                }

                launch {
                    homeViewModel.uiState.collect { state ->
                        if (mapViewModel.uiState.value.selectedStatus != state.selectedStatus) {
                            mapViewModel.setStatusFilter(state.selectedStatus)
                        }
                        val statusLabel = state.selectedStatus?.let(::statusToShortText)
                        binding.chipHeaderFilters.text = if (statusLabel != null) {
                            getString(R.string.header_action_filters_active, statusLabel)
                        } else {
                            getString(R.string.header_action_filters)
                        }
                    }
                }
            }
        }
    }

    private fun statusToShortText(status: IncidentStatus): String = getString(
        when (status) {
            IncidentStatus.PENDIENTE -> R.string.status_pending
            IncidentStatus.EN_REVISION -> R.string.status_in_review
            IncidentStatus.ASIGNADA -> R.string.status_assigned
            IncidentStatus.EN_PROCESO -> R.string.status_in_progress
            IncidentStatus.RESUELTA -> R.string.status_resolved
            IncidentStatus.RECHAZADA -> R.string.status_rejected
        }
    )

    private fun updateStatusBarIconsForCurrentTheme() {
        val isNightMode =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            !isNightMode
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())

            binding.appBarLayout.updatePadding(top = systemBars.top)
            val bottomInset = maxOf(systemBars.bottom, ime.bottom)
            view.updatePadding(
                left = systemBars.left,
                right = systemBars.right,
                bottom = bottomInset
            )
            windowInsets
        }
    }
}
