package com.fixit.benidorm.data.session

import android.content.Context
import androidx.core.content.edit
import com.fixit.benidorm.data.local.dao.UserDao
import com.fixit.benidorm.data.local.entity.User
import com.fixit.benidorm.data.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserSession(
    val userId: Long,
    val name: String,
    val email: String,
    val role: UserRole
)

class SessionManager(
    context: Context,
    private val userDaoProvider: () -> UserDao,
    private val onBeforeRestore: suspend () -> Unit = {}
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _currentSession = MutableStateFlow<UserSession?>(null)
    val currentSession: StateFlow<UserSession?> = _currentSession.asStateFlow()

    fun saveSession(user: User) {
        prefs.edit {
            clear()
            putLong(KEY_USER_ID, user.userId)
        }
        _currentSession.value = UserSession(
            userId = user.userId,
            name = user.name,
            email = user.email,
            role = user.role
        )
    }

    suspend fun restoreSessionFromDatabase(): UserSession? {
        onBeforeRestore()
        val storedUserId = prefs.getLong(KEY_USER_ID, NO_USER_ID)
        if (storedUserId == NO_USER_ID) {
            _currentSession.value = null
            return null
        }

        val userInDb = userDaoProvider().findById(storedUserId)
        return if (userInDb != null) {
            val verifiedSession = UserSession(
                userId = userInDb.userId,
                name = userInDb.name,
                email = userInDb.email,
                role = userInDb.role
            )
            _currentSession.value = verifiedSession
            verifiedSession
        } else {
            clearSession()
            null
        }
    }

    fun clearSession() {
        prefs.edit { clear() }
        _currentSession.value = null
    }

    private companion object {
        const val PREFS_NAME = "fixit_benidorm_session"
        const val KEY_USER_ID = "user_id"
        const val NO_USER_ID = -1L
    }
}
