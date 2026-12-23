package app.nouri

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.util.Locale

enum class FixDecision {
    Hold,
    Advance,
    Restart,
}

// Hold the anchor during small movements. Long gaps start a new segment so a paused
// activity or lost signal never silently adds the straight-line distance across the gap.
fun judgeStep(meters: Float, seconds: Double, accuracy: Float): FixDecision =
    when {
        seconds <= 0 || accuracy !in 0f..25f || !meters.isFinite() -> FixDecision.Hold
        seconds > 60 -> FixDecision.Restart
        meters < maxOf(4f, accuracy * .75f) -> FixDecision.Hold
        meters / seconds > 30.0 -> FixDecision.Hold
        else -> FixDecision.Advance
    }

@Composable
fun DistanceControl(running: Boolean, onStep: (Float) -> Unit) {
    val ctx = LocalContext.current
    val manager = remember(ctx) { ctx.getSystemService(LocationManager::class.java) }
    var enabled by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val step by rememberUpdatedState(onStep)
    fun toggle(allow: Boolean) {
        enabled = allow
        status = if (allow) "" else "Precise location is off. You can enter a distance manually."
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            toggle(it[ACCESS_FINE_LOCATION] == true)
        }
    SwitchLine("Measure distance with GPS", enabled) { on ->
        when {
            !on -> {
                enabled = false
                status = ""
            }
            ctx.checkSelfPermission(ACCESS_FINE_LOCATION) == PERMISSION_GRANTED -> toggle(true)
            else -> permission.launch(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION))
        }
    }
    if (enabled && running) {
        LifecycleResumeEffect(manager) {
            var previous: Location? = null
            var listening = true
            status = "Waiting for a GPS signal"
            val listener =
                object : LocationListener {
                    override fun onLocationChanged(fix: Location) {
                        if (!listening || !enabled || !running) return
                        val age = SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos
                        if (
                            !fix.hasAccuracy() ||
                                fix.accuracy !in 0f..25f ||
                                age !in 0..15_000_000_000L
                        ) {
                            status = "Waiting for a more accurate signal"
                            return
                        }
                        status = "GPS active  ·  Accuracy ±${fix.accuracy.toInt()} m"
                        val anchor = previous
                        if (anchor == null) {
                            previous = fix
                            return
                        }
                        val delta = (fix.elapsedRealtimeNanos - anchor.elapsedRealtimeNanos) / 1e9
                        val meters = anchor.distanceTo(fix)
                        when (judgeStep(meters, delta, maxOf(fix.accuracy, anchor.accuracy))) {
                            FixDecision.Advance -> {
                                step(meters)
                                previous = fix
                            }
                            FixDecision.Restart -> previous = fix
                            FixDecision.Hold -> Unit
                        }
                    }

                    override fun onProviderDisabled(provider: String) {
                        previous = null
                        status = "Turn on location in Android settings."
                    }

                    override fun onProviderEnabled(provider: String) {
                        status = "Waiting for a GPS signal"
                    }

                    @Deprecated("Legacy callback")
                    override fun onStatusChanged(
                        provider: String?,
                        status: Int,
                        extras: android.os.Bundle?,
                    ) {}
                }
            if (ctx.checkSelfPermission(ACCESS_FINE_LOCATION) != PERMISSION_GRANTED) toggle(false)
            else
                try {
                    val provider = LocationManager.GPS_PROVIDER
                    manager.requestLocationUpdates(
                        provider,
                        2000L,
                        0f,
                        listener,
                        android.os.Looper.getMainLooper(),
                    )
                    if (!manager.isProviderEnabled(provider)) listener.onProviderDisabled(provider)
                } catch (e: SecurityException) {
                    toggle(false)
                } catch (e: IllegalArgumentException) {
                    enabled = false
                    status = "GPS is unavailable on this device."
                }
            onPauseOrDispose {
                listening = false
                previous = null
                runCatching { manager.removeUpdates(listener) }
            }
        }
    }
    if (status.isNotBlank() && (!enabled || running))
        Txt(status, 14, if (enabled) readable(mint) else muted, semi)
    Hint(
        "GPS adds distance only while this timer is running and visible. The clock continues in the background. Nouri stores no route."
    )
}

fun addMeters(km: String, meters: Float) =
    String.format(Locale.US, "%.3f", km.amount() + meters / 1000.0)
