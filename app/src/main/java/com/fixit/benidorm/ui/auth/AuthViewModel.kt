package com.fixit.benidorm.ui.auth

import android.util.Patterns
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fixit.benidorm.R
import com.fixit.benidorm.core.AppError
import com.fixit.benidorm.core.AppResult
import com.fixit.benidorm.data.repository.UserRepository
import com.fixit.benidorm.data.session.SessionManager
import com.fixit.benidorm.data.session.UserSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    @StringRes val nameErrorRes: Int? = null,
    @StringRes val emailErrorRes: Int? = null,
    @StringRes val passwordErrorRes: Int? = null,
    @StringRes val confirmPasswordErrorRes: Int? = null,
    @StringRes val generalErrorRes: Int? = null,
    val isAuthenticated: Boolean = false
)

class AuthViewModel(
    private val userRepository: UserRepository,
    private val sessionManager: SessionManager
) : ViewModel() {
    val currentSession: StateFlow<UserSession?> = sessionManager.currentSession

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val verifiedSession = sessionManager.restoreSessionFromDatabase()
            if (verifiedSession != null) {
                _uiState.update { it.copy(isAuthenticated = true) }
            }
        }
    }

    fun login(email: String, password: String) {
        val trimmedEmail = email.trim()
        val emailError = when {
            trimmedEmail.isEmpty() -> R.string.error_required_field
            !Patterns.EMAIL_ADDRESS.matcher(trimmedEmail).matches() -> R.string.error_invalid_email
            else -> null
        }
        val passwordError = if (password.isBlank()) R.string.error_required_field else null

        if (emailError != null || passwordError != null) {
            _uiState.update {
                it.copy(
                    emailErrorRes = emailError,
                    passwordErrorRes = passwordError,
                    generalErrorRes = null
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isLoading = true,
                emailErrorRes = null,
                passwordErrorRes = null,
                generalErrorRes = null
            )
        }

        viewModelScope.launch {
            when (val result = userRepository.login(trimmedEmail, password)) {
                is AppResult.Success -> {
                    sessionManager.saveSession(result.data)
                    _uiState.update { it.copy(isLoading = false, isAuthenticated = true) }
                }

                is AppResult.Failure -> {
                    val errorRes = when (result.error) {
                        AppError.INVALID_CREDENTIALS -> R.string.error_invalid_credentials
                        else -> R.string.error_generic
                    }
                    _uiState.update { it.copy(isLoading = false, generalErrorRes = errorRes) }
                }
            }
        }
    }

    fun registerNeighbor(
        name: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String
    ) {
        val trimmedName = name.trim()
        val trimmedEmail = email.trim()

        val nameError = if (trimmedName.isEmpty()) R.string.error_required_field else null
        val emailError = when {
            trimmedEmail.isEmpty() -> R.string.error_required_field
            !Patterns.EMAIL_ADDRESS.matcher(trimmedEmail).matches() -> R.string.error_invalid_email
            else -> null
        }
        val passwordError = when {
            password.isBlank() -> R.string.error_required_field
            password.length < MIN_PASSWORD_LENGTH -> R.string.error_password_too_short
            else -> null
        }
        val confirmError = when {
            confirmPassword.isBlank() -> R.string.error_required_field
            confirmPassword != password -> R.string.error_passwords_do_not_match
            else -> null
        }

        if (nameError != null || emailError != null || passwordError != null || confirmError != null) {
            _uiState.update {
                it.copy(
                    nameErrorRes = nameError,
                    emailErrorRes = emailError,
                    passwordErrorRes = passwordError,
                    confirmPasswordErrorRes = confirmError,
                    generalErrorRes = null
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                isLoading = true,
                nameErrorRes = null,
                emailErrorRes = null,
                passwordErrorRes = null,
                confirmPasswordErrorRes = null,
                generalErrorRes = null
            )
        }

        viewModelScope.launch {
            val result = userRepository.registerNeighbor(
                name = trimmedName,
                email = trimmedEmail,
                password = password,
                phone = phone.trim().ifEmpty { null }
            )
            when (result) {
                is AppResult.Success -> {
                    sessionManager.saveSession(result.data)
                    _uiState.update { it.copy(isLoading = false, isAuthenticated = true) }
                }

                is AppResult.Failure -> {
                    if (result.error == AppError.EMAIL_ALREADY_REGISTERED) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                emailErrorRes = R.string.error_email_already_registered
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                generalErrorRes = R.string.error_generic
                            )
                        }
                    }
                }
            }
        }
    }

    fun clearErrors() {
        _uiState.update {
            it.copy(
                nameErrorRes = null,
                emailErrorRes = null,
                passwordErrorRes = null,
                confirmPasswordErrorRes = null,
                generalErrorRes = null
            )
        }
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6
    }
}
