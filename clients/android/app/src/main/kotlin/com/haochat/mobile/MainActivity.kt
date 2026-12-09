package com.haochat.mobile

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.haochat.mobile.ui.HaoChatApp
import com.haochat.mobile.ui.HaoChatTheme
import com.haochat.mobile.ui.ThemePreferenceStore
import android.Manifest
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import androidx.annotation.RequiresApi
import androidx.activity.viewModels
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import com.haochat.sync.SessionLifecyclePolicy

class MainActivity : ComponentActivity() {
    private val permissionPreferences by lazy {
        getSharedPreferences("haochat-permission-state", MODE_PRIVATE)
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val mainViewModel: MainViewModel by viewModels()
    private val themePreferences by lazy { ThemePreferenceStore(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HaoChatTheme(themePreferences.current.value) {
                HaoChatApp(mainViewModel, themePreferences.current.value, themePreferences::update)
            }
        }
        handleNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_NOTIFICATIONS, false) == true) {
            intent.removeExtra(EXTRA_OPEN_NOTIFICATIONS)
            mainViewModel.requestNotificationCenter()
        }
    }

    override fun onStart() {
        super.onStart()
        mainViewModel.onAppForeground()
    }

    override fun onStop() {
        mainViewModel.onAppBackground()
        super.onStop()
    }

    fun requestNotificationPermission() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val permissionGranted = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val requestedBefore = permissionPreferences.getBoolean("notification-requested", false)
        if (SessionLifecyclePolicy.shouldRequestNotificationPermission(
                apiLevel = Build.VERSION.SDK_INT,
                hasSession = mainViewModel.state.value.session != null,
                permissionGranted = permissionGranted,
                requestedBefore = requestedBefore,
            )
        ) {
            permissionPreferences.edit { putBoolean("notification-requested", true) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestNotificationPermissionOnAndroid13()
            }
        }
    }

    @RequiresApi(33)
    private fun requestNotificationPermissionOnAndroid13() {
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val EXTRA_OPEN_NOTIFICATIONS = "com.haochat.mobile.OPEN_NOTIFICATIONS"
    }
}
