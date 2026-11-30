package com.example.pollinatorpathways

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.coroutines.resume

data class Mission(val park: String, val distanceM: Int, val points: Int, val reason: String)

@Composable
fun MissionsTab(onStartSurvey: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("pp", android.content.Context.MODE_PRIVATE) }
    var missions by remember { mutableStateOf<List<Mission>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val points = prefs.getInt("bee_points", 0)

    LaunchedEffect(reload) {
        error = null
        try {
            var lat = 53.3438; var lon = -6.2546                      // Trinity / city centre fallback
            val hasLoc = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasLoc) {
                @Suppress("MissingPermission")
                val loc = suspendCancellableCoroutine<android.location.Location?> { cont ->
                    LocationServices.getFusedLocationProviderClient(ctx).lastLocation
                        .addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resume(null) }
                }
                if (loc != null) { lat = loc.latitude; lon = loc.longitude }
            }
            val j = withContext(Dispatchers.IO) { Api.get("route=missions&lat=$lat&lon=$lon") }
            val a: JSONArray = j.getJSONArray("missions")
            val list = (0 until a.length()).map { i -> a.getJSONObject(i).let { Mission(it.getString("park"), it.getInt("distance_m"), it.getInt("points"), it.getString("reason")) } }
            missions = list
            // remembered so the survey upload can award the points when a mission park gets surveyed
            prefs.edit().putStringSet("mission_parks", list.map { "${it.park}|${it.points}" }.toSet()).apply()
        } catch (e: Exception) { error = e.message ?: "network error" }
    }

    Column(Modifier.fillMaxSize().background(Bee.Cream).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("🍯 Bee Missions", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = Bee.Brown)
        Text("These spots are still 'estimated' on the map. Survey one to turn the guess into a real reading!", color = Bee.Brown, fontSize = 13.sp)
        Card(colors = CardDefaults.cardColors(containerColor = Bee.Honey), shape = RoundedCornerShape(20.dp)) {
            Text("🐝 Bee points: $points", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Bee.Brown, modifier = Modifier.fillMaxWidth().padding(16.dp))
        }
        val list = missions
        if (list == null) {
            Text(if (error == null) "🐝 Looking for gaps near you…" else "Couldn't load missions ($error)", color = Bee.Brown)
            if (error != null) Button(onClick = { reload++ }, colors = ButtonDefaults.buttonColors(containerColor = Bee.Rose)) { Text("Try again") }
        } else if (list.isEmpty()) {
            Text("Every nearby spot has been surveyed - amazing! 🌸", color = Bee.Brown)
        } else list.forEach { m ->
            Card(colors = CardDefaults.cardColors(containerColor = Bee.Paper), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(m.park, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Bee.Brown, modifier = Modifier.weight(1f))
                        Text("+${m.points} 🐝", fontWeight = FontWeight.ExtraBold, color = Bee.DeepRose)
                    }
                    Text("📍 ${if (m.distanceM >= 1000) "%.1f km".format(m.distanceM / 1000.0) else "${m.distanceM} m"} away", color = Bee.Brown, fontSize = 13.sp)
                    Text(m.reason, color = Bee.Brown, fontSize = 12.sp)
                    Button(onClick = onStartSurvey, colors = ButtonDefaults.buttonColors(containerColor = Bee.Rose), shape = RoundedCornerShape(14.dp)) { Text("📷 Start survey", color = androidx.compose.ui.graphics.Color.White) }
                }
            }
        }
    }
}
