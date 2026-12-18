package com.smartir.remote.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.smartir.remote.data.db.TimerDao
import com.smartir.remote.data.db.TimerEntity
import com.smartir.remote.data.repo.RemoteRepository
import com.smartir.remote.ir.RemoteSender
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Sends a button later, also when the app is closed. Timers are stored, so a reboot does not lose them. */
@Singleton
class TimerScheduler @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val dao: TimerDao,
    private val remotes: RemoteRepository,
    private val sender: RemoteSender,
) {
    private val alarms: AlarmManager? = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    /** Without this permission (Android 12+) the system may deliver a timer some minutes late. */
    fun canBeExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms?.canScheduleExactAlarms() == true

    fun observe(remoteId: Long): Flow<List<TimerEntity>> = dao.observe(remoteId)

    suspend fun add(remoteId: Long, command: String, minutes: Int) {
        val t = TimerEntity(remoteId = remoteId, command = command, fireAt = System.currentTimeMillis() + minutes * 60_000L)
        arm(t.copy(id = dao.insert(t)))
    }

    suspend fun cancel(t: TimerEntity) {
        dao.delete(t.id)
        alarms?.cancel(pending(t.id))
    }

    suspend fun cancelForRemote(remoteId: Long) = dao.getForRemote(remoteId).forEach { cancel(it) }

    /** Called by the alarm. The row is removed first, so a timer can never fire twice. */
    suspend fun fire(id: Long) {
        val t = dao.get(id) ?: return
        if (dao.delete(id) == 0) return
        val remote = remotes.get(t.remoteId) ?: return
        sender.send(remote, t.command, wait = true)
    }

    /** Alarms are forgotten after a reboot or an update; timers that are long overdue are dropped. */
    suspend fun rearm() {
        val now = System.currentTimeMillis()
        for (t in dao.getAll()) if (t.fireAt < now - 60_000) dao.delete(t.id) else arm(t)
    }

    private fun arm(t: TimerEntity) {
        val am = alarms ?: return
        val pi = pending(t.id)
        try {
            if (canBeExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.fireAt, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.fireAt, pi)
        } catch (e: SecurityException) { // the permission was withdrawn in this very moment
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.fireAt, pi)
        }
    }

    private fun pending(id: Long): PendingIntent = PendingIntent.getBroadcast(
        ctx, id.toInt(),
        Intent(ctx, TimerReceiver::class.java).setAction(TimerReceiver.ACTION_FIRE).putExtra(TimerReceiver.EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
