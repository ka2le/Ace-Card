package dev.kalle.discgolf

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    lateinit var store: ScoreStore; private set
    lateinit var cloud: ChatWorkbench; private set
    private var listener: LocationListener? = null
    var location by mutableStateOf<Point?>(null); private set
    var accuracy by mutableFloatStateOf(Float.MAX_VALUE); private set
    var locationError by mutableStateOf<String?>(null); private set
    var locating by mutableStateOf(false); private set
    var locationResult: ((Point) -> Unit)? = null
    var locationAttempt by mutableIntStateOf(0); private set
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = ScoreStore(this)
        cloud = ChatWorkbench(this, lifecycleScope)
        setContent { DiscTheme { DiscApp(this, store, cloud) } }
    }
    override fun onResume() { super.onResume(); if (::cloud.isInitialized) cloud.foreground(); if (hasLocation()) locate() }
    override fun onPause() { super.onPause(); if (::cloud.isInitialized) cloud.background(); stopLocation() }
    override fun onDestroy() { if (isFinishing && ::cloud.isInitialized) cloud.close(); super.onDestroy() }
    fun hasLocation() = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun locate() {
        locationError = null
        location = null; accuracy = Float.MAX_VALUE
        if (!hasLocation()) { locationError = "Location access is off. Allow location to find your course, or choose a course below."; return }
        stopLocation(); locating = true
        val manager = getSystemService(LocationManager::class.java)
        fun receive(fix: Location) {
            if (fix.accuracy > 1200f) { locationError = "Location is too approximate to choose a course. Choose one below or enable precise location."; return }
            location = Point(fix.latitude, fix.longitude); accuracy = fix.accuracy
            locationError = null; locationAttempt++
            locationResult?.invoke(location!!); locationResult = null
            stopLocation()
        }
        try {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { manager.isProviderEnabled(it) }
            val cached = providers.mapNotNull { manager.getLastKnownLocation(it) }
                .filter { (android.os.SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1000000000 < 300 }
                .minByOrNull { it.accuracy }
            if (cached != null && cached.accuracy <= 1200) { receive(cached); return }
            if (providers.isEmpty()) { locating = false; locationError = "Phone location is switched off. Turn it on or choose a course."; return }
            val callback = object : LocationListener {
                override fun onLocationChanged(fix: Location) { receive(fix) }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
                @Deprecated("Deprecated in Android") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            listener = callback
            providers.forEach { manager.requestLocationUpdates(it, 1000L, 0f, callback, mainLooper) }
            lifecycleScope.launchWhenResumed {
                delay(20000)
                if (listener === callback) { stopLocation(); locationError = "No GPS fix yet. Try again or choose a course."; locationResult = null }
            }
        } catch (_: SecurityException) { stopLocation(); locationError = "Location permission changed. Allow location or choose a course." }
    }
    private fun stopLocation() { listener?.let { getSystemService(LocationManager::class.java).removeUpdates(it) }; listener = null; locating = false }
}
