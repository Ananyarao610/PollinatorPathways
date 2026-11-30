package com.example.pollinatorpathways

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private fun flightLabel(x: Double) = when { x < 0.05 -> "No flying"; x < 0.4 -> "Marginal"; x < 0.75 -> "Good"; else -> "Great" }
private fun flightEmoji(x: Double) = when { x < 0.05 -> "😴"; x < 0.4 -> "🌥️"; x < 0.75 -> "🐝"; else -> "☀️🐝" }

@Composable
fun WeatherTab() {
    var w by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try { w = withContext(Dispatchers.IO) { Api.get("route=weather") } } catch (e: Exception) { error = e.message ?: "network error" }
    }
    Column(Modifier.fillMaxSize().background(Bee.Cream).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("☁️ Bee Weather", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = Bee.Brown)
        Text("Flowers only help if bees can fly. Live Dublin weather tells us when they can.", color = Bee.Brown, fontSize = 13.sp)
        val j = w
        if (j == null) {
            Text(if (error == null) "🐝 Checking the sky…" else "No weather yet ($error)", color = Bee.Brown)
            if (error != null) Button(onClick = { reload++ }, colors = ButtonDefaults.buttonColors(containerColor = Bee.Rose)) { Text("Try again") }
        } else {
            val now = j.getJSONObject("now"); val fl = j.getJSONObject("flight_now"); val bw = j.optJSONObject("best_window")
            Card(colors = CardDefaults.cardColors(containerColor = Bee.Paper), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Can bees fly right now?", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Bee.Brown)
                    listOf("solitary" to "Solitary bees", "bumblebee" to "Bumblebees").forEach { (k, label) ->
                        val x = fl.getDouble(k)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${flightEmoji(x)}  $label", color = Bee.Brown, fontSize = 15.sp)
                            Box(Modifier.background(if (x < 0.05) Bee.Sand else if (x < 0.4) Bee.Honey else Bee.Rose, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                                Text(flightLabel(x), fontWeight = FontWeight.Bold, color = if (x >= 0.75) Color.White else Bee.Brown)
                            }
                        }
                        val win = bw?.optString(k, "")?.takeIf { it.isNotEmpty() && it != "null" }
                        Text(if (win != null) "Best window today: $win" else "No good flying window left today", fontSize = 12.sp, color = Bee.Brown)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("🌡️ ${now.optDouble("temp_c")}°C", color = Bee.Brown)
                        Text("💨 ${now.optDouble("wind_ms")} m/s", color = Bee.Brown)
                        Text("🌧️ ${now.optDouble("rain_mm")} mm", color = Bee.Brown)
                    }
                }
            }
            val hours = j.optJSONArray("hourly")
            if (hours != null && hours.length() > 0) {
                Card(colors = CardDefaults.cardColors(containerColor = Bee.Paper), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Today, hour by hour (solitary bees)", fontWeight = FontWeight.Bold, color = Bee.Brown)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                            for (i in 0 until hours.length()) {
                                val h = hours.getJSONObject(i); val x = h.getDouble("flight_solitary")
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.width(16.dp).height((6 + 60 * x).dp).background(if (x < 0.05) Bee.Sand else Bee.scoreColour((x * 0.8).toFloat()), RoundedCornerShape(5.dp)))
                                    Text(h.getString("hour").take(2), fontSize = 10.sp, color = Bee.Brown)
                                }
                            }
                        }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Bee.Blush), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("How weather data helps the bees 🌼", fontWeight = FontWeight.Bold, color = Bee.Brown)
                    Text("• Flight index: a flower-rich patch is useless if it is too cold, windy or wet to fly (about 10-13°C minimum; bumblebees cope with colder, windier days).", fontSize = 12.sp, color = Bee.Brown)
                    Text("• Survey trust: every survey is stamped with the weather it was recorded in; rainy or windy surveys count for less.", fontSize = 12.sp, color = Bee.Brown)
                    Text("• Mission timing: the best window above is when a survey trip helps most.", fontSize = 12.sp, color = Bee.Brown)
                    Text("Updated hourly from Open-Meteo.", fontSize = 11.sp, color = Bee.Brown)
                }
            }
        }
    }
}
