package com.hospital.patientcaller.audio

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Điều phối độc quyền micro & luồng phát giữa LiveIntercomEngine và HybridAnnouncerEngine,
 * đảm bảo không bao giờ có 2 AudioRecord mở cùng lúc gây lỗi STATE_UNINITIALIZED.
 */
class AudioSessionCoordinator {
    private val micMutex = Mutex()

    suspend fun <T> withMicLock(block: suspend () -> T): T = micMutex.withLock {
        block()
    }

    suspend fun <T> tryWithMicLock(block: suspend () -> T): T? {
        if (!micMutex.tryLock()) return null
        return try {
            block()
        } finally {
            micMutex.unlock()
        }
    }
}
