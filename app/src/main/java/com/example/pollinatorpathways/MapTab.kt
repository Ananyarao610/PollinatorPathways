package com.example.pollinatorpathways

import android.graphics.Color as AColor
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polygon

private const val SOLITARY_REACH_M = 200.0
private const val BUMBLEBEE_REACH_M = 1000.0
private const val FLOWER_RICH = 0.15f          // Snack or better counts as "flower-rich"

private val usingCarto get() = !Config.CARTO_KEY.startsWith("PASTE_")

/** CARTO "Voyager" raster tiles when a key is configured, otherwise OpenStreetMap's public tiles. */
private fun basemap(): ITileSource =
    if (!usingCarto) TileSourceFactory.MAPNIK
    else object : OnlineTileSourceBase("CartoVoyager", 0, 19, 256, ".png", arrayOf("https://basemaps.cartocdn.com/rastertiles/voyager/")) {
        override fun getTileURLString(pMapTileIndex: Long): String =
            baseUrl + MapTileIndex.getZoom(pMapTileIndex) + "/" + MapTileIndex.getX(pMapTileIndex) + "/" +
                MapTileIndex.getY(pMapTileIndex) + mImageFilenameEnding + "?key=" + Config.CARTO_KEY
    }

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (selected) Bee.Rose else Color.White.copy(alpha = 0.85f))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp)
    ) { Text(text, color = if (selected) Color.White else Bee.Brown, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
}

@Composable
fun MapTab(onSurveyHere: () -> Unit) {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf<MapData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var monthIdx by remember { mutableIntStateOf(0) }          // 0 = Now, 1..4 = May..Aug
    var reach by remember { mutableIntStateOf(0) }             // 0 = solitary 200 m, 1 = bumblebee 1 km
    var selected by remember { mutableStateOf<MapCell?>(null) }
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var mapRef by remember { mutableStateOf<MapView?>(null) }
    val polygons = remember { HashMap<String, Polygon>() }
    val reachOverlay = remember { arrayOfNulls<Polygon>(1) }

    LaunchedEffect(reloadKey) {
        error = null
        try { data = withContext(Dispatchers.IO) { Api.loadMap() } }
        catch (e: Exception) { error = e.message ?: "network error" }
    }
    LaunchedEffect(selected) {
        detail = null
        val id = selected?.id ?: return@LaunchedEffect
        try { detail = withContext(Dispatchers.IO) { Api.get("route=cell&id=$id") } } catch (_: Exception) { }
    }

    // keep the osmdroid MapView in step with the activity lifecycle
    DisposableEffect(mapRef) {
        val act = ctx as ComponentActivity
        val obs = LifecycleEventObserver { _, e ->
            when (e) { Lifecycle.Event.ON_RESUME -> mapRef?.onResume(); Lifecycle.Event.ON_PAUSE -> mapRef?.onPause(); else -> {} }
        }
        act.lifecycle.addObserver(obs)
        mapRef?.onResume()
        onDispose { act.lifecycle.removeObserver(obs); mapRef?.onPause() }
    }

    fun styleCell(p: Polygon, c: MapCell, d: MapData, isSel: Boolean) {
        val fill = Bee.scoreColour(d.scoreAt(c, monthIdx)).copy(alpha = 0.66f)
        p.fillPaint.color = fill.toArgb()
        p.fillPaint.style = Paint.Style.FILL
        p.outlinePaint.color = if (isSel) Bee.Brown.toArgb() else if (c.frames > 0 && monthIdx == 0) AColor.parseColor("#552D36") else AColor.parseColor("#B08968")
        p.outlinePaint.strokeWidth = if (isSel) 7f else if (c.frames > 0 && monthIdx == 0) 4f else 1f
    }

    // build the hex polygons once, when both the data and the map exist
    LaunchedEffect(data, mapRef) {
        val d = data; val mv = mapRef
        if (d == null || mv == null || polygons.isNotEmpty()) return@LaunchedEffect
        d.cells.forEach { c ->
            val poly = Polygon(mv)
            poly.points = c.boundary.map { GeoPoint(it.lat, it.lon) }
            styleCell(poly, c, d, false)
            poly.setOnClickListener { _, _, _ -> selected = c; true }
            polygons[c.id] = poly
            mv.overlays.add(poly)
        }
        mv.invalidate()
    }
    // recolour on slider change / selection change
    LaunchedEffect(monthIdx, selected, data) {
        val d = data ?: return@LaunchedEffect
        d.cells.forEach { c -> polygons[c.id]?.let { styleCell(it, c, d, c.id == selected?.id) } }
        mapRef?.invalidate()
    }
    // bee-reach circle around the selected cell
    LaunchedEffect(selected, reach) {
        val mv = mapRef ?: return@LaunchedEffect
        reachOverlay[0]?.let { mv.overlays.remove(it) }
        reachOverlay[0] = null
        val s = selected
        if (s != null) {
            val circle = Polygon(mv)
            circle.points = Polygon.pointsAsCircle(GeoPoint(s.centre.lat, s.centre.lon), if (reach == 0) SOLITARY_REACH_M else BUMBLEBEE_REACH_M)
            circle.fillPaint.color = Bee.Honey.copy(alpha = 0.18f).toArgb()
            circle.outlinePaint.color = Bee.Brown.toArgb()
            circle.outlinePaint.strokeWidth = 4f
            circle.setOnClickListener { _, _, _ -> false }
            reachOverlay[0] = circle
            mv.overlays.add(circle)
        }
        mv.invalidate()
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                MapView(c).apply {
                    setTileSource(basemap())
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    controller.setZoom(13.5)
                    controller.setCenter(GeoPoint(53.3438, -6.2546))
                    minZoomLevel = 10.0
                    mapRef = this
                }
            }
        )

        // ---- top controls: month slider + reach switch
        Card(
            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp).fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Bee.Paper.copy(alpha = 0.94f)),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("🐝 Pollinator Pathways", fontWeight = FontWeight.ExtraBold, color = Bee.Brown, fontSize = 16.sp)
                    Text(SLIDER_LABELS[monthIdx], fontWeight = FontWeight.Bold, color = Bee.DeepRose, fontSize = 16.sp)
                }
                Slider(
                    value = monthIdx.toFloat(), onValueChange = { monthIdx = it.toInt().coerceIn(0, 4) },
                    valueRange = 0f..4f, steps = 3,
                    colors = SliderDefaults.colors(thumbColor = Bee.Rose, activeTrackColor = Bee.Rose, inactiveTrackColor = Bee.Blush)
                )
                Text(
                    if (monthIdx == 0) "Now: latest surveys blended with the research data. ${if (data?.month in 5..8) "" else "(Off-season - few flowers expected.)"}"
                    else "${SLIDER_LABELS[monthIdx]}: expected bee food from Irish research data (Dryad) - slide through the season!",
                    fontSize = 11.sp, color = Bee.Brown
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Bee reach:", fontSize = 12.sp, color = Bee.Brown)
                    Chip("Solitary 200 m", reach == 0) { reach = 0 }
                    Chip("Bumblebee 1 km", reach == 1) { reach = 1 }
                }
            }
        }

        // ---- map credit (required by OpenStreetMap / CARTO)
        Text(
            if (usingCarto) "© OpenStreetMap contributors © CARTO" else "© OpenStreetMap contributors",
            fontSize = 10.sp, color = Bee.Brown,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 70.dp)
                .background(Bee.Paper.copy(alpha = 0.8f)).padding(horizontal = 4.dp)
        )

        // ---- loading / error
        if (data == null) {
            Card(Modifier.align(Alignment.Center).padding(24.dp), colors = CardDefaults.cardColors(containerColor = Bee.Paper), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (error == null) "🐝 Fetching the flower map…" else "Couldn't load the map: $error", color = Bee.Brown, fontWeight = FontWeight.SemiBold)
                    if (error != null) Button(onClick = { reloadKey++ }, colors = ButtonDefaults.buttonColors(containerColor = Bee.Rose)) { Text("Try again") }
                }
            }
        }

        // ---- bottom: legend or detail card
        Column(Modifier.align(Alignment.BottomCenter).padding(10.dp)) {
            val d = data; val sel = selected
            if (d != null && sel != null) DetailCard(d, sel, monthIdx, reach, detail, onSurveyHere, onClose = { selected = null })
            else Card(colors = CardDefaults.cardColors(containerColor = Bee.Paper.copy(alpha = 0.94f)), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("Desert", "Snack", "Buffet").forEachIndexed { i, t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(Bee.TierColours[i]))
                            Spacer(Modifier.width(5.dp)); Text("$t", fontSize = 12.sp, color = Bee.Brown)
                        }
                    }
                    Text("Tap a hexagon 🔎", fontSize = 12.sp, color = Bee.Brown, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DetailCard(d: MapData, sel: MapCell, monthIdx: Int, reach: Int, detail: JSONObject?, onSurveyHere: () -> Unit, onClose: () -> Unit) {
    val park = d.parks[sel.parkId]
    val score = d.scoreAt(sel, monthIdx)
    val tier = if (score < 0.15f) 0 else if (score < 0.40f) 1 else 2
    val radius = if (reach == 0) SOLITARY_REACH_M else BUMBLEBEE_REACH_M
    val rich = d.cells.count { it.id != sel.id && distanceM(sel.centre, it.centre) <= radius && d.scoreAt(it, monthIdx) >= FLOWER_RICH }
    val monthKey = (if (monthIdx == 0) 8 else SLIDER_MONTHS[monthIdx - 1]).toString()      // "Now" shows the latest season on record
    val m = detail?.optJSONObject("months")?.optJSONObject(monthKey)
    val obs = detail?.optJSONObject("observed")

    Card(colors = CardDefaults.cardColors(containerColor = Bee.Paper), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(16.dp).heightIn(max = 330.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(park.name, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Bee.Brown)
                    Text("${park.typology} • ${detail?.optString("habitat_note").orEmpty().ifEmpty { "green space" }}", fontSize = 12.sp, color = Bee.Brown)
                }
                Text("✕", fontSize = 20.sp, modifier = Modifier.clickable { onClose() }.padding(6.dp), color = Bee.Brown)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Bee.TierColours[tier]).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("${Bee.TierEmoji[tier]} ${listOf("Desert", "Snack", "Buffet")[tier]}", fontWeight = FontWeight.Bold, color = if (tier == 2) Color.White else Bee.Brown)
                }
                Text(
                    if (monthIdx == 0) (if (sel.frames > 0) "Observed: ${sel.frames} survey frames" else "Estimated - not surveyed yet")
                    else "Expected in ${SLIDER_LABELS[monthIdx]} (research data)", fontSize = 12.sp, color = Bee.Brown
                )
            }
            Text(listOf(
                "Few flowers here: a bee crossing this patch finds little to eat.",
                "Some flowers: enough for a quick refuel on the way.",
                "Plenty of flowers: a great stepping stone on a pollinator pathway."
            )[tier], color = Bee.Brown, fontSize = 13.sp)
            Text(
                if (rich == 0) "🏜️ No flower-rich spots within ${radius.toInt()} m: isolated for ${if (reach == 0) "solitary bees" else "bumblebees"}."
                else "🌼 $rich flower-rich spots within ${radius.toInt()} m - reachable for ${if (reach == 0) "solitary bees" else "bumblebees"}.",
                fontWeight = FontWeight.SemiBold, color = Bee.DeepRose, fontSize = 13.sp
            )
            if (obs != null && monthIdx == 0) {
                val cols = obs.optJSONArray("colours")?.let { a -> (0 until a.length()).joinToString(", ") { a.getString(it) } }.orEmpty()
                Text("📷 Your surveys: ${obs.optInt("n")} frames from ${obs.optInt("surveys")} survey(s); flower colours seen: ${cols.ifEmpty { "none clear" }}", fontSize = 12.sp, color = Bee.Brown)
            }
            if (m == null) {
                Text(if (detail == null) "Loading details…" else "No research records for this habitat/month.", fontSize = 12.sp, color = Bee.Brown)
            } else {
                val plants = m.optJSONArray("plants")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }.orEmpty()
                val pols = m.optJSONArray("pollinators")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }.orEmpty()
                val g = m.optJSONObject("groups")
                val total = (if (g == null) 1 else g.keys().asSequence().sumOf { g.optInt(it) }).coerceAtLeast(1)
                fun pct(k: String) = (100 * (g?.optInt(k) ?: 0)) / total
                Text("🌿 ${if (monthIdx == 0) "Last season (Aug)" else SLIDER_LABELS[monthIdx]} bee plants: ${plants.joinToString(", ")}", fontSize = 12.sp, color = Bee.Brown)
                Text("🐝 Recorded visitors: ${pols.joinToString(", ")}", fontSize = 12.sp, color = Bee.Brown)
                Text("Visits by bumblebees ${pct("bumblebee")}% • honeybees ${pct("honeybee")}% • solitary bees ${pct("solitary_bee")}% • hoverflies/other ${pct("other")}%", fontSize = 11.sp, color = Bee.Brown)
            }
            Button(onClick = onSurveyHere, colors = ButtonDefaults.buttonColors(containerColor = Bee.Honey, contentColor = Bee.Brown), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Text("📷  Survey here", fontWeight = FontWeight.Bold)
            }
        }
    }
}
