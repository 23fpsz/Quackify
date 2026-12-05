package com.quackify.backend.core.auth

/** Invalidates delayed responses and singleton account state, even when switching back to the same ID. */
object AccountEpoch {
    private val epoch = java.util.concurrent.atomic.AtomicLong(0)
    fun current(): Long = epoch.get()
    fun advance(): Long = epoch.incrementAndGet()
}
