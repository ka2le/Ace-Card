package dev.kalle.discgolf

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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

enum class LocationProblem(private val english: String, private val englishAction: String) {
    Permission("Location access is off. Choose a course manually or allow location.", "App permissions"),
    Services("Phone location is switched off. Turn it on or choose a course.", "Location settings"),
    Approximate("Location is too approximate to choose a course. Choose manually or enable precise location.", "App permissions"),
    Timeout("No location fix yet. Try again or choose a course.", "Retry");

    val message: String get() = uiText(english, when (this) {
        Permission -> "Platsåtkomst är avstängd. Välj bana manuellt eller ge platsåtkomst."
        Services -> "Telefonens platstjänster är avstängda. Aktivera dem eller välj en bana."
        Approximate -> "Positionen är för osäker för att välja bana. Välj manuellt eller aktivera exakt position."
        Timeout -> "Ingen position hittades. Försök igen eller välj en bana."
    })
    val action: String get() = uiText(englishAction, when (this) {
        Permission, Approximate -> "Appbehörigheter"
        Services -> "Platsinställningar"
        Timeout -> "Försök igen"
    })
}

class MainActivity : ComponentActivity() {
    lateinit var store: ScoreStore; private set
    lateinit var cloud: ChatWorkbench; private set
    private var listener: LocationListener? = null
    var location by mutableStateOf<Point?>(null); private set
    var accuracy by mutableFloatStateOf(Float.MAX_VALUE); private set
    var locationError by mutableStateOf<LocationProblem?>(null); private set
    var locating by mutableStateOf(false); private set
    var locationResult: ((Point) -> Unit)? = null
    var locationAttempt by mutableIntStateOf(0); private set
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLanguage.load(this)
        enableEdgeToEdge()
        store = ScoreStore(this)
        cloud = ChatWorkbench(this, lifecycleScope)
        setContent { LanguageContent { DiscTheme { DiscApp(this, store, cloud) } } }
    }
    override fun onResume() { super.onResume(); if (::cloud.isInitialized) cloud.foreground(); if (getSharedPreferences("preferences", 0).getBoolean("asked-location", false)) locate() }
    override fun onPause() { super.onPause(); if (::cloud.isInitialized) cloud.background(); stopLocation() }
    override fun onDestroy() { if (isFinishing && ::cloud.isInitialized) cloud.close(); super.onDestroy() }
    fun hasLocation() = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun recoverLocation() {
        when (locationError) {
            LocationProblem.Permission, LocationProblem.Approximate -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            LocationProblem.Services -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            else -> locate()
        }
    }
    fun locate() {
        stopLocation()
        locationError = null
        location = null; accuracy = Float.MAX_VALUE
        if (!hasLocation()) { locationError = LocationProblem.Permission; return }
        locating = true
        val manager = getSystemService(LocationManager::class.java)
        fun receive(fix: Location) {
            if (fix.accuracy > 1200f) { locationError = LocationProblem.Approximate; return }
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
            if (providers.isEmpty()) { locating = false; locationError = LocationProblem.Services; return }
            val callback = object : LocationListener {
                override fun onLocationChanged(fix: Location) { receive(fix) }
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {
                    if (!manager.isLocationEnabled) { stopLocation(); locationError = LocationProblem.Services }
                }
                @Deprecated("Deprecated in Android") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            }
            listener = callback
            providers.forEach { manager.requestLocationUpdates(it, 1000L, 0f, callback, mainLooper) }
            lifecycleScope.launchWhenResumed {
                delay(20000)
                if (listener === callback) { stopLocation(); if (locationError != LocationProblem.Approximate) locationError = LocationProblem.Timeout }
            }
        } catch (_: SecurityException) { stopLocation(); locationError = LocationProblem.Permission }
    }
    private fun stopLocation() { listener?.let { getSystemService(LocationManager::class.java).removeUpdates(it) }; listener = null; locating = false }
}
