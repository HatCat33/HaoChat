package com.haochat.mobile

import android.os.Bundle
import android.app.PictureInPictureParams
import android.graphics.Rect
import android.view.View
import android.view.WindowManager
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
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
import com.haochat.mobile.notification.RtcIncomingCallNotification

class MainActivity : ComponentActivity() {
    private val permissionPreferences by lazy {
        getSharedPreferences("haochat-permission-state", MODE_PRIVATE)
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val mainViewModel: MainViewModel by viewModels()
    private val themePreferences by lazy { ThemePreferenceStore(applicationContext) }
    private val smallWindow = mutableStateOf(false)
    private val supportsCallWindow by lazy {
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    private val callLayout = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        if (Build.VERSION.SDK_INT >= 31) updateCallWindow(view, mainViewModel.canEnterRtcPictureInPicture())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        smallWindow.value = isInPictureInPictureMode
        addOnPictureInPictureModeChangedListener { smallWindow.value = it.isInPictureInPictureMode }
        setContent {
            HaoChatTheme(themePreferences.current.value) {
                HaoChatApp(mainViewModel, themePreferences.current.value, themePreferences::update,
                    inCallWindow = smallWindow.value)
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
            mainViewModel.requestNotificationCenter(
                com.haochat.mobile.notification.NotificationSyncWorker.consumeTarget(this, intent))
        }
        intent?.getStringExtra(RtcIncomingCallNotification.EXTRA_CALL_ID)?.let { callId ->
            val action = intent.getStringExtra(RtcIncomingCallNotification.EXTRA_CALL_ACTION)
            intent.removeExtra(RtcIncomingCallNotification.EXTRA_CALL_ID)
            intent.removeExtra(RtcIncomingCallNotification.EXTRA_CALL_ACTION)
            if (action == RtcIncomingCallNotification.ACTION_ACCEPT &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                mainViewModel.openRtcCall(callId)
                mainViewModel.showError("请在通话页面授予麦克风权限后接听")
            } else if (action == null) mainViewModel.openRtcCall(callId)
            else mainViewModel.handleRtcNotificationAction(callId, action)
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

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= 31 || !supportsCallWindow || !mainViewModel.canEnterRtcPictureInPicture()) return
        val bounds = Rect()
        if (!window.decorView.getGlobalVisibleRect(bounds)) return
        try {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setSourceRectHint(bounds).build())
        } catch (_: IllegalStateException) {
            // Activity is already leaving the foreground. Keep the call in the regular surface.
        }
    }

    internal fun setCallWindowEnabled(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < 31 || !supportsCallWindow) return
        val decor = window.decorView
        decor.removeOnLayoutChangeListener(callLayout)
        if (enabled) decor.addOnLayoutChangeListener(callLayout)
        updateCallWindow(decor, enabled)
    }

    @RequiresApi(31)
    private fun updateCallWindow(view: View, enabled: Boolean) {
        if (isFinishing || isDestroyed) return
        val bounds = Rect()
        val params = PictureInPictureParams.Builder()
        if (enabled && view.getGlobalVisibleRect(bounds)) {
            params.setSourceRectHint(bounds).setAutoEnterEnabled(true)
        } else {
            params.setAutoEnterEnabled(false)
        }
        setPictureInPictureParams(params.build())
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

    fun setSensitiveContentProtected(protected: Boolean) {
        if (protected) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    @RequiresApi(33)
    private fun requestNotificationPermissionOnAndroid13() {
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val EXTRA_OPEN_NOTIFICATIONS = "com.haochat.mobile.OPEN_NOTIFICATIONS"
    }
}
