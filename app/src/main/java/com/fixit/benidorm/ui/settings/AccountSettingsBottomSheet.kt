package com.fixit.benidorm.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.fixit.benidorm.FixItApplication
import com.fixit.benidorm.R
import com.fixit.benidorm.data.model.UserRole
import com.fixit.benidorm.data.session.AppThemeMode
import com.fixit.benidorm.databinding.FragmentAccountSettingsSheetBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class AccountSettingsBottomSheet : BottomSheetDialogFragment() {
    private var _binding: FragmentAccountSettingsSheetBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAccountSettingsSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val container = (requireActivity().application as FixItApplication).container
        val sessionManager = container.sessionManager
        val themePreferences = container.themePreferences

        val currentMode = themePreferences.themeMode.value
        val checkedButtonId = when (currentMode) {
            AppThemeMode.SYSTEM -> R.id.buttonThemeSystem
            AppThemeMode.LIGHT -> R.id.buttonThemeLight
            AppThemeMode.DARK -> R.id.buttonThemeDark
        }
        binding.toggleGroupTheme.check(checkedButtonId)

        binding.toggleGroupTheme.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val newMode = when (checkedId) {
                R.id.buttonThemeLight -> AppThemeMode.LIGHT
                R.id.buttonThemeDark -> AppThemeMode.DARK
                else -> AppThemeMode.SYSTEM
            }
            if (themePreferences.themeMode.value != newMode) {
                dismissAllowingStateLoss()
                themePreferences.setThemeMode(newMode)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                sessionManager.currentSession.collect { session ->
                    binding.cardActiveSession.isVisible = session != null
                    binding.buttonSheetLogout.isVisible = session != null

                    if (session != null) {
                        binding.textSheetUserName.text = session.name
                        binding.textSheetUserEmail.text = session.email
                        binding.chipSheetUserRole.setText(
                            when (session.role) {
                                UserRole.VECINO -> R.string.role_neighbor
                                UserRole.TECNICO -> R.string.role_technician
                                UserRole.ADMINISTRADOR -> R.string.role_admin
                            }
                        )
                    }
                }
            }
        }

        binding.buttonSheetLogout.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.dialog_logout_title)
                .setMessage(R.string.dialog_logout_message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_confirm) { _, _ ->
                    dismiss()
                    sessionManager.clearSession()
                }
                .show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "AccountSettingsBottomSheet"
    }
}
