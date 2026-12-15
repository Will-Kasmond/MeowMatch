package com.meowmatch.domain

import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import java.util.concurrent.atomic.AtomicBoolean

internal object AppCheckInstaller {
    private val installed = AtomicBoolean(false)

    fun ensureInstalled() {
        if (installed.compareAndSet(false, true)) {
            runCatching {
                Firebase.appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
            }
        }
    }
}
