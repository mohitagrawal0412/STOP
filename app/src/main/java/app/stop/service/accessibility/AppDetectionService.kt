package app.stop.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import app.stop.MainActivity
import app.stop.data.StopDatabase
import app.stop.service.session.SessionClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AppDetectionService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var overlay: InterventionOverlay? = null
    private var interceptedPackage: String? = null
    private var lastEventPackage: String? = null
    private var lastEventAt = 0L
    private var expiryJob: Job? = null

    companion object {
        @Volatile private var connectedService: AppDetectionService? = null
        fun clearInterceptedPackage(packageName: String) {
            connectedService?.mainHandler?.post {
                val service = connectedService ?: return@post
                if (service.interceptedPackage == packageName) {
                    service.interceptedPackage = null
                    service.lastEventPackage = null
                    service.overlay?.remove()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connectedService = this
        overlay = InterventionOverlay(this, getSystemService(WINDOW_SERVICE) as WindowManager)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        if (packageName == this.packageName) return
        val eventTime = SystemClock.elapsedRealtime()
        if (lastEventPackage == packageName && eventTime - lastEventAt < 900L) return
        lastEventPackage = packageName
        lastEventAt = eventTime
        if (interceptedPackage != null && interceptedPackage != packageName) {
            expiryJob?.cancel()
            expiryJob = null
            mainHandler.post { overlay?.remove() }
            interceptedPackage = null
        }
        if (isSystemPackage(packageName) || interceptedPackage == packageName) return

        scope.launch {
            val dao = StopDatabase.get(applicationContext).stopDao()
            val session = dao.activeSessionOnce() ?: return@launch
            if (SessionClock.remainingMillis(applicationContext, session) <= 0L) {
                dao.clearSession()
                return@launch
            }
            val blocked = dao.selectedBlockedAppsOnce().firstOrNull { it.packageName == packageName } ?: return@launch
            interceptedPackage = packageName
            val remaining = SessionClock.remainingMillis(applicationContext, session)
            expiryJob?.cancel()
            expiryJob = launch {
                delay(remaining)
                dao.clearSession()
                interceptedPackage = null
                mainHandler.post { overlay?.remove() }
            }
            mainHandler.post {
                overlay?.show(blocked.label,
                    onOpenStop = {
                        interceptedPackage = null
                        startActivity(Intent(this@AppDetectionService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra(MainActivity.EXTRA_OPEN_BLOCK_INTERVENTION, true)
                        })
                    },
                    onContinue = {
                        startActivity(Intent(this@AppDetectionService, ContinueWithReflectionActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            putExtra(ContinueWithReflectionActivity.EXTRA_TARGET_PACKAGE, packageName)
                            putExtra(ContinueWithReflectionActivity.EXTRA_TARGET_LABEL, blocked.label)
                        })
                    }
                )
            }
        }
    }

    override fun onInterrupt() { expiryJob?.cancel(); mainHandler.post { overlay?.remove() }; interceptedPackage = null }

    override fun onDestroy() {
        mainHandler.post { overlay?.remove(); overlay = null }
        expiryJob?.cancel()
        if (connectedService === this) connectedService = null
        scope.cancel()
        super.onDestroy()
    }

    private fun isSystemPackage(name: String): Boolean {
        if (name == packageName || name == "android") return true
        val lower = name.lowercase()
        return lower.startsWith("com.android.systemui") || lower.contains("settings") || lower.contains("permissioncontroller") ||
            lower.contains("packageinstaller") || lower.contains("emergency") || lower.contains("telecom") ||
            lower.contains("incallui") || lower.contains("dialer") || lower.contains("phone")
    }
}
