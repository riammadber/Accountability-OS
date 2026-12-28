package com.accountabilityos.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.accountabilityos.app.data.remote.SupabaseSyncService
import com.accountabilityos.app.presentation.AccountabilityNavApp
import com.accountabilityos.domain.repository.AccountabilityRepository
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {

    private val supabaseSync: SupabaseSyncService by inject()
    private val repository: AccountabilityRepository by inject()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> /* Permission result handled gracefully by DailyReminderWorker */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        handleIncomingAuthIntent(intent)
        enableEdgeToEdge()
        setContent {
            AccountabilityNavApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingAuthIntent(intent)
    }

    private fun handleIncomingAuthIntent(incoming: Intent?) {
        val intentToHandle = incoming ?: return
        supabaseSync.handleAuthDeepLink(
            intent = intentToHandle,
            onSessionReady = { userId, email, isRecovery ->
                lifecycleScope.launch {
                    repository.completeAuthFromDeepLink(
                        userId = userId,
                        email = email,
                        isRecovery = isRecovery
                    )
                }
            },
            onAuthError = { err ->
                repository.reportAuthDeepLinkError(
                    errorCode = err.errorCode,
                    description = err.description,
                    isExpiredOrInvalid = err.isExpiredOrInvalid,
                    isRecovery = err.isRecovery
                )
            }
        )
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
