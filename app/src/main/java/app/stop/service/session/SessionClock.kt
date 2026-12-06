package app.stop.service.session

import android.content.Context
import android.provider.Settings
import android.os.SystemClock
import app.stop.data.CommitmentSessionEntity
import kotlin.math.min

object SessionClock {
    const val HOUR_MILLIS = 60L * 60L * 1000L
    const val MIN_HOURS = 1
    const val MAX_HOURS = 8

    fun bootCount(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
    }.getOrDefault(-1)

    fun newSession(context: Context, durationHours: Int, nowWall: Long = System.currentTimeMillis(), nowElapsed: Long = SystemClock.elapsedRealtime()): CommitmentSessionEntity {
        val durationMillis = durationHours.coerceIn(MIN_HOURS, MAX_HOURS) * HOUR_MILLIS
        return CommitmentSessionEntity(
            startedAtMillis = nowWall,
            expiresAtMillis = nowWall + durationMillis,
            startedElapsedMillis = nowElapsed,
            durationMillis = durationMillis,
            bootCount = bootCount(context)
        )
    }

    fun remainingMillis(context: Context, session: CommitmentSessionEntity, nowWall: Long = System.currentTimeMillis(), nowElapsed: Long = SystemClock.elapsedRealtime()): Long {
        if (session.durationMillis <= 0L) return 0L
        if (session.bootCount >= 0 && bootCount(context) == session.bootCount) {
            return (session.startedElapsedMillis + session.durationMillis - nowElapsed).coerceIn(0L, session.durationMillis)
        }
        // After reboot, wall time is the only persistent clock. Clamp to the original
        // duration so a changed clock can never silently create a longer commitment.
        return min(session.durationMillis, session.expiresAtMillis - nowWall).coerceAtLeast(0L)
    }
}
