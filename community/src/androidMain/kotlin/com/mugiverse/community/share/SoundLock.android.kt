package com.mugiverse.community.share

internal actual class SoundLock {
    private val lock = java.util.concurrent.locks.ReentrantLock()
    actual fun enter() = lock.lock()
    actual fun leave() = lock.unlock()
}
