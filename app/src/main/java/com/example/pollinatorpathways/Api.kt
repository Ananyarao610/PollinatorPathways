package com.example.pollinatorpathways

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos
import kotlin.math.hypot

data class LatLon(val lat: Double, val lon: Double)
data class MapCell(val id: String, val parkId: Int, val centre: LatLon, val boundary: List<LatLon>,
                   val score: Float, val tier: Int, val frames: Int)
data class MapPark(val id: Int, val name: String, val typology: String, val habitat: String, val areaM2: Int, val cells: Int)
data class MapData(val month: Int, val parks: List<MapPark>, val cells: List<MapCell>,
                   val habitatPrior: Map<String, Map<Int, Float>>)

val SLIDER_MONTHS = listOf(5, 6, 7, 8)
val SLIDER_LABELS = listOf("Now", "May", "Jun", "Jul", "Aug")

/** Approximate distance in metres (accurate enough at Dublin scale). */
fun distanceM(a: LatLon, b: LatLon): Double {
    val x = Math.toRadians(b.lon - a.lon) * cos(Math.toRadians((a.lat + b.lat) / 2))
    val y = Math.toRadians(b.lat - a.lat)
    return 6371000.0 * hypot(x, y)
}

/** Score of a cell for the slider position: 0 = "Now" (surveys + prior), 1..4 = May..Aug (Dryad prior only). */
fun MapData.scoreAt(cell: MapCell, monthIdx: Int): Float =
    if (monthIdx == 0) cell.score
    else habitatPrior[parks[cell.parkId].habitat]?.get(SLIDER_MONTHS[monthIdx - 1]) ?: 0f

object Api {
    private fun base() = Config.API_URL.trimEnd('/') + "/"

    private fun request(method: String, query: String, body: JSONObject?): JSONObject {
        var c: HttpURLConnection? = null
        try {
            c = (URL(base() + (if (query.isNotEmpty()) "?$query" else "")).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 30_000
                readTimeout = 90_000
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-upload-token", Config.UPLOAD_TOKEN)
                }
            }
            if (body != null) c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("HTTP $code: ${text.take(160)}")
            return if (text.isNotBlank()) JSONObject(text) else JSONObject()
        } finally { c?.disconnect() }
    }

    fun get(query: String): JSONObject = request("GET", query, null)
    fun post(body: JSONObject): JSONObject = request("POST", "", body)

    fun loadMap(): MapData {
        val j = get("route=map")
        val parks = j.getJSONArray("parks").let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let {
            MapPark(it.getInt("id"), it.getString("name"), it.getString("typology"), it.getString("habitat"),
                it.getInt("area_m2"), it.getInt("n_cells")) } } }
        val cells = j.getJSONArray("cells").let { a -> (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val c = o.getJSONArray("c"); val b = o.getJSONArray("b")
            MapCell(o.getString("id"), o.getInt("p"), LatLon(c.getDouble(0), c.getDouble(1)),
                (0 until b.length()).map { k -> b.getJSONArray(k).let { LatLon(it.getDouble(0), it.getDouble(1)) } },
                o.getDouble("s").toFloat(), o.getInt("t"), o.getInt("n")) } }
        val hp = j.getJSONObject("habitat_prior")
        val prior = hp.keys().asSequence().associateWith { h ->
            val m = hp.getJSONObject(h)
            m.keys().asSequence().associate { it.toInt() to m.getDouble(it).toFloat() }
        }
        return MapData(j.getInt("month"), parks, cells, prior)
    }
}
