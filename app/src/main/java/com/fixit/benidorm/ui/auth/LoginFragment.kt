package com.fixit.benidorm.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.fixit.benidorm.BuildConfig
import com.fixit.benidorm.R
import com.fixit.benidorm.data.local.DatabaseSeeder
import com.fixit.benidorm.databinding.FragmentLoginBinding
import com.fixit.benidorm.ui.AppViewModelProvider
import kotlinx.coroutines.launch

class LoginFragment : Fragment() {
    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by viewModels { AppViewModelProvider.Factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupListeners()
        setupDebugDemoAccess()
        observeUiState()
    }

    private fun setupListeners() {
        binding.editEmail.doAfterTextChanged { binding.inputLayoutEmail.error = null }
        binding.editPassword.doAfterTextChanged { binding.inputLayoutPassword.error = null }

        binding.buttonLogin.setOnClickListener {
            viewModel.login(
                email = binding.editEmail.text?.toString().orEmpty(),
                password = binding.editPassword.text?.toString().orEmpty()
            )
        }

        binding.buttonGoToRegister.setOnClickListener {
            findNavController().navigate(R.id.action_loginFragment_to_registerFragment)
        }
    }

    private fun setupDebugDemoAccess() {
        binding.cardDemoAccess.isVisible = BuildConfig.DEBUG
        if (!BuildConfig.DEBUG) return

        binding.chipDemoNeighbor.setOnClickListener {
            fillAndSubmitDemoCredentials(
                email = DatabaseSeeder.NEIGHBOR_PAULA_EMAIL,
                password = DatabaseSeeder.NEIGHBOR_PASSWORD
            )
        }
        binding.chipDemoTechnician.setOnClickListener {
            fillAndSubmitDemoCredentials(
                email = DatabaseSeeder.TECHNICIAN_JAVIER_EMAIL,
                password = DatabaseSeeder.TECHNICIAN_PASSWORD
            )
        }
        binding.chipDemoAdmin.setOnClickListener {
            fillAndSubmitDemoCredentials(
                email = DatabaseSeeder.ADMIN_EMAIL,
                password = DatabaseSeeder.ADMIN_PASSWORD
            )
        }
    }

    private fun fillAndSubmitDemoCredentials(email: String, password: String) {
        if (!BuildConfig.DEBUG) return
        binding.editEmail.setText(email)
        binding.editPassword.setText(password)
        viewModel.login(email, password)
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    binding.buttonLogin.isEnabled = !state.isLoading
                    binding.inputLayoutEmail.error = state.emailErrorRes?.let(::getString)
                    binding.inputLayoutPassword.error = state.passwordErrorRes?.let(::getString)

                    binding.textAuthError.isVisible = state.generalErrorRes != null
                    if (state.generalErrorRes != null) {
                        binding.textAuthError.text = getString(state.generalErrorRes)
                    }

                    if (state.isAuthenticated) {
                        navigateToHome()
                    }
                }
            }
        }
    }

    private fun navigateToHome() {
        if (findNavController().currentDestination?.id == R.id.loginFragment) {
            findNavController().navigate(R.id.action_loginFragment_to_mapFragment)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
