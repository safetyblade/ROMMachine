package com.swordfish.lemuroid.app.shared.profile

import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Register before STARTED. The device credential must be controlled by the parent.
 * No insecure-device fallback. Activity destruction invalidates an in-flight request;
 * a cancelled caller cannot reuse the eventual result or launch another prompt until it returns.
 */
internal class DeviceParentCredentialVerifier(
    private val activity: ComponentActivity,
) : ParentCredentialVerifier {
    private var pending: CancellableContinuation<Boolean>? = null
    private val launcher =
        activity.activityResultRegistry.register(
            "cartdeck-parent-${UUID.randomUUID()}",
            activity,
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            val request = pending
            pending = null
            if (request?.isActive == true) request.resume(result.resultCode == Activity.RESULT_OK)
        }

    init {
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    val request = pending
                    pending = null
                    if (request?.isActive == true) request.resume(false)
                }
            },
        )
    }

    @Suppress("DEPRECATION")
    override suspend fun verify(): Boolean =
        withContext(Dispatchers.Main.immediate) {
            if (pending != null || activity.isFinishing || activity.isDestroyed ||
                !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) {
                return@withContext false
            }
            val keyguard = activity.getSystemService(KeyguardManager::class.java)
            if (keyguard?.isDeviceSecure != true) return@withContext false
            val intent =
                keyguard.createConfirmDeviceCredentialIntent("Grown-Ups", "Verify the device owner")
                    ?: return@withContext false
            suspendCancellableCoroutine { continuation ->
                pending = continuation
                try {
                    launcher.launch(intent)
                } catch (_: RuntimeException) {
                    pending = null
                    if (continuation.isActive) continuation.resume(false)
                }
            }
        }
}
