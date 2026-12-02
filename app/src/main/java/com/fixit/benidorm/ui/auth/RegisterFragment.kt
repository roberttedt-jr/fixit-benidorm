package com.fixit.benidorm.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.fixit.benidorm.R
import com.fixit.benidorm.databinding.FragmentRegisterBinding
import com.fixit.benidorm.ui.AppViewModelProvider
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class RegisterFragment : Fragment() {
    private var _binding: FragmentRegisterBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by viewModels { AppViewModelProvider.Factory }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRegisterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupListeners()
        observeUiState()
    }

    private fun setupListeners() {
        binding.editName.doAfterTextChanged { binding.inputLayoutName.error = null }
        binding.editEmail.doAfterTextChanged { binding.inputLayoutEmail.error = null }
        binding.editPassword.doAfterTextChanged { binding.inputLayoutPassword.error = null }
        binding.editConfirmPassword.doAfterTextChanged { binding.inputLayoutConfirmPassword.error = null }

        binding.buttonRegister.setOnClickListener {
            viewModel.registerNeighbor(
                name = binding.editName.text?.toString().orEmpty(),
                email = binding.editEmail.text?.toString().orEmpty(),
                phone = binding.editPhone.text?.toString().orEmpty(),
                password = binding.editPassword.text?.toString().orEmpty(),
                confirmPassword = binding.editConfirmPassword.text?.toString().orEmpty()
            )
        }

        binding.buttonBackToLogin.setOnClickListener {
            findNavController().popBackStack()
        }
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    binding.buttonRegister.isEnabled = !state.isLoading
                    binding.inputLayoutName.error = state.nameErrorRes?.let(::getString)
                    binding.inputLayoutEmail.error = state.emailErrorRes?.let(::getString)
                    binding.inputLayoutPassword.error = state.passwordErrorRes?.let(::getString)
                    binding.inputLayoutConfirmPassword.error = state.confirmPasswordErrorRes?.let(::getString)

                    if (state.generalErrorRes != null) {
                        Snackbar.make(binding.root, state.generalErrorRes, Snackbar.LENGTH_SHORT).show()
                        viewModel.clearErrors()
                    }

                    if (state.isAuthenticated &&
                        findNavController().currentDestination?.id == R.id.registerFragment
                    ) {
                        findNavController().navigate(R.id.action_registerFragment_to_mapFragment)
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
