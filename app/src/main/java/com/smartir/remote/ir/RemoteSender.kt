package com.smartir.remote.ir

import com.smartir.remote.data.db.RemoteEntity
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.data.repo.RemoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

enum class SendResult { SENT, BUSY, MISSING, FAILED }

/** The only place that transmits buttons of saved remotes: used by every screen and by the timer. */
@Singleton
class RemoteSender @Inject constructor(
    private val transmitter: IrTransmitter,
    private val remotes: RemoteRepository,
    private val profiles: ProfileRepository,
) {
    private val lock = Mutex()
    private val cache = ConcurrentHashMap<String, IrProfile>()
    private var toggle = false
    private var lastTouch = 0L

    val isAvailable: Boolean get() = transmitter.isAvailable

    suspend fun profile(id: String): IrProfile? =
        cache[id] ?: profiles.getById(id)?.also { cache[id] = it }

    /**
     * @param wait false: a busy transmitter drops the request, so holding a key can never queue signals
     * @param newPress false while a key is held; RC5 and RC6 devices need to know the difference
     */
    suspend fun send(remote: RemoteEntity, command: String, wait: Boolean, newPress: Boolean = true): SendResult {
        val p = profile(remote.overrideMap()[command] ?: remote.profileId) ?: return SendResult.MISSING
        val r = send(p, command, wait, newPress)
        val now = System.currentTimeMillis()
        if (r == SendResult.SENT && now - lastTouch > 5000) {
            lastTouch = now
            remotes.touch(remote.id)
        }
        return r
    }

    suspend fun send(p: IrProfile, command: String, wait: Boolean, newPress: Boolean = true): SendResult {
        val def = p.commands[command] ?: return SendResult.MISSING
        if (wait) lock.lock() else if (!lock.tryLock()) return SendResult.BUSY
        try {
            if (newPress) toggle = !toggle
            val signal = IrEncoder.encode(p, def, toggle)
            val started = System.nanoTime()
            withContext(Dispatchers.Default) { transmitter.transmit(signal) }
            val spent = (System.nanoTime() - started) / 1_000_000
            delay((signal.durationMs - spent).coerceAtLeast(0) + GAP_MS)
            return SendResult.SENT
        } catch (e: IrException) {
            return SendResult.FAILED
        } finally {
            lock.unlock()
        }
    }

    private companion object { const val GAP_MS = 35L }
}
