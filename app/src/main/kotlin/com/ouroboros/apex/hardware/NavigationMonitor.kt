package com.ouroboros.apex.hardware

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.ouroboros.apex.core.EgoEngine
import kotlin.math.abs

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  NAVIGATION MONITOR — GPS + Accelerometer Tracker       ║
 * ║  Real-time speed, ETA, bearing deltas, threshold alerts ║
 * ╚══════════════════════════════════════════════════════════╝
 */
class NavigationMonitor(private val context: Context) : SensorEventListener {

    companion object {
        private const val TAG = "NavigationMonitor"
        private const val DRIVING_SPEED_THRESHOLD_KMH = 60.0
        private const val WALKING_SPEED_THRESHOLD_KMH = 6.0
        private const val BEARING_DELTA_TURN_DEG = 30.0
        private const val UPDATE_INTERVAL_MS = 3000L
        private const val FASTEST_INTERVAL_MS = 1000L
    }

    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null

    private var lastLocation: Location? = null
    private var lastBearing: Float = 0f
    private var destinationLat: Double = 0.0
    private var destinationLon: Double = 0.0
    private var isTracking = false

    var onLocationUpdate: ((location: Location, speedKmh: Double, etaMinutes: Double) -> Unit)? = null
    var onTurnDetected: ((direction: String, bearingDelta: Float) -> Unit)? = null
    var onSpeedAlert: ((speedKmh: Double) -> Unit)? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val location = result.lastLocation ?: return
            processLocation(location)
        }
    }

    fun init() {
        fusedClient = LocationServices.getFusedLocationProviderClient(context)
        sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        Log.i(TAG, "NavigationMonitor ready.")
    }

    fun startTracking(destLat: Double = 0.0, destLon: Double = 0.0) {
        if (!hasPermission()) {
            Log.e(TAG, "Location permission not granted.")
            return
        }
        destinationLat = destLat
        destinationLon = destLon
        isTracking = true

        val request = LocationRequest.Builder(UPDATE_INTERVAL_MS)
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis(FASTEST_INTERVAL_MS)
            .build()

        fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }

        Log.i(TAG, "Tracking started. Destination: ($destLat, $destLon)")
        EgoEngine.speak("Navigation monitor active. I will track your position and alert on deviations.")
    }

    fun stopTracking() {
        fusedClient.removeLocationUpdates(locationCallback)
        sensorManager.unregisterListener(this)
        isTracking = false
        Log.i(TAG, "Tracking stopped.")
    }

    fun setDestination(lat: Double, lon: Double) {
        destinationLat = lat
        destinationLon = lon
        Log.d(TAG, "Destination updated: ($lat, $lon)")
    }

    private fun processLocation(location: Location) {
        val speedMps = location.speed  // m/s
        val speedKmh = speedMps * 3.6

        // ETA calculation
        val etaMinutes = if (destinationLat != 0.0 && speedKmh > 0) {
            val results = FloatArray(1)
            Location.distanceBetween(
                location.latitude, location.longitude,
                destinationLat, destinationLon, results
            )
            (results[0] / 1000.0) / speedKmh * 60.0  // minutes
        } else -1.0

        onLocationUpdate?.invoke(location, speedKmh, etaMinutes)

        // Bearing delta turn detection
        if (lastLocation != null) {
            val currentBearing = lastLocation!!.bearingTo(location)
            val delta = abs(currentBearing - lastBearing)
            if (delta > BEARING_DELTA_TURN_DEG) {
                val dir = if (currentBearing > lastBearing) "right" else "left"
                onTurnDetected?.invoke(dir, delta)
                Log.d(TAG, "Turn detected: $dir (Δ${delta}°)")
            }
            lastBearing = currentBearing
        }

        // Speed threshold alerts
        when {
            speedKmh > DRIVING_SPEED_THRESHOLD_KMH -> {
                onSpeedAlert?.invoke(speedKmh)
                EgoEngine.announceVelocityAlert(speedKmh)
            }
            speedKmh > WALKING_SPEED_THRESHOLD_KMH && speedKmh < 20.0 -> {
                Log.d(TAG, "Walking pace: ${speedKmh}km/h")
            }
        }

        lastLocation = location
        Log.d(TAG, "Speed: ${String.format("%.1f", speedKmh)} km/h | ETA: ${String.format("%.0f", etaMinutes)} min")
    }

    // ── SensorEventListener ───────────────────────────────

    override fun onSensorChanged(event: SensorEvent?) {
        // Accelerometer data available for motion context if needed
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}
