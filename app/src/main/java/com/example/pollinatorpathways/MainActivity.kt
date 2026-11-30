package com.example.pollinatorpathways

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.Location
import android.os.Bundle
import android.os.Environment
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.sp
import org.osmdroid.config.Configuration

private const val FRAME_INTERVAL_MS = 5_000L

data class GpsSample(
    val timestampMs: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val altitudeMeters: Double
)

data class FrameRecord(
    val frameId: Int,
    val timestampUtc: String,
    val videoOffsetMs: Long,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val gpsTimeDifferenceMs: Long?,
    val imageFilename: String
)

class MainActivity : ComponentActivity() {
    private val samples = mutableStateListOf<GpsSample>()
    private val frames = mutableStateListOf<FrameRecord>()
    private var isRecording by mutableStateOf(false)
    private var isProcessing by mutableStateOf(false)
    private var surveyComplete by mutableStateOf(false)
    private var showSummary by mutableStateOf(false)
    private var isUploading by mutableStateOf(false)
    private var uploadStatus by mutableStateOf("Not uploaded yet")
    private var status by mutableStateOf("Ready — grant camera and location permissions to begin")
    private var cameraReady by mutableStateOf(false)
    private var videoCapture: VideoCapture<Recorder>? = null
    private var cameraPreview: Preview? = null
    private var activeRecording: androidx.camera.video.Recording? = null
    private var previewView: PreviewView? = null
    private var locationCallback: LocationCallback? = null
    private var surveyStartMs: Long = 0L
    private var currentVideoFile: File? = null
    private var currentSurveyDir: File? = null
    private var pendingStart = false
    private var selectedTab by mutableIntStateOf(0)       // 0 Map, 1 Weather, 2 Survey, 3 Missions
    private val prefs by lazy { getSharedPreferences("pp", MODE_PRIVATE) }
    private val userId: String by lazy {
        prefs.getString("user_id", null) ?: java.util.UUID.randomUUID().toString().take(8)
            .also { prefs.edit().putString("user_id", it).apply() }
    }
    private val processingExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(this) }

    private val utcFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private fun utc(ms: Long): String = synchronized(utcFormatter) { utcFormatter.format(Date(ms)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // osmdroid: keep its tile cache inside the app's own cache folder (no storage permission needed)
        // blocked-tile images from an earlier build may be cached on the phone: clear them once
        if (prefs.getString("tile_cache_version", null) != "3") {
            File(cacheDir, "osmdroid").deleteRecursively()
            prefs.edit().putString("tile_cache_version", "3").apply()
        }
        Configuration.getInstance().apply {
            load(this@MainActivity, getSharedPreferences("osmdroid", MODE_PRIVATE))
            userAgentValue = "PollinatorPathways/0.2 (TCD CS7NS4 student project; ${Config.CONTACT_EMAIL})"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        setContent { PollinatorTheme { AppRoot() } }
    }

    @Composable
    private fun AppRoot() {
        val tabs = listOf("🗺️" to "Map", "☁️" to "Weather", "📷" to "Survey", "🍯" to "Missions")
        Scaffold(
            containerColor = Bee.Cream,
            bottomBar = {
                NavigationBar(containerColor = Bee.Blush) {
                    tabs.forEachIndexed { i, (emoji, label) ->
                        NavigationBarItem(
                            selected = selectedTab == i, onClick = { selectedTab = i },
                            icon = { Text(emoji, fontSize = 20.sp) },
                            label = { Text(label, color = Bee.Brown) }
                        )
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (selectedTab) {
                    0 -> MapTab(onSurveyHere = { selectedTab = 2 })
                    1 -> WeatherTab()
                    2 -> CollectorScreen()
                    else -> MissionsTab(onStartSurvey = { selectedTab = 2 })
                }
            }
        }
    }

    @Composable
    private fun CollectorScreen() {
        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->
            val locationAllowed = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                result[Manifest.permission.ACCESS_COARSE_LOCATION] == true || hasLocationPermission()
            val cameraAllowed = result[Manifest.permission.CAMERA] == true || hasCameraPermission()
            if (locationAllowed && cameraAllowed) {
                pendingStart = true
                previewView?.let { bindCamera(it) }
                status = "Permissions granted — preparing camera"
            } else status = "Camera and location permissions are required for a survey"
        }
        val bundleExportLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip")
        ) { uri -> if (uri != null) exportSurveyZip(uri) else status = "Survey ZIP export cancelled" }

        val pink = Bee.Blush
        val darkBrown = Bee.Brown
        val rose = Bee.Rose
        val yellow = Bee.Honey
        val cream = Bee.Paper

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .background(pink).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("🐝", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    Text("Pollinator Pathways", style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold, color = darkBrown)
                    Text("Walk, record, and help map pollinator habitats 🌼",
                        style = MaterialTheme.typography.bodySmall, color = darkBrown,
                        textAlign = TextAlign.Center)
                }
                Spacer(Modifier.width(8.dp))
                Text("🌸", style = MaterialTheme.typography.titleLarge)
            }

            if (showSummary && surveyComplete) {
                Card(colors = CardDefaults.cardColors(containerColor = cream), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("🌷  Survey Complete!", style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, color = darkBrown, modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center)
                        Text("Thank you for helping the pollinators 🐝", color = darkBrown,
                            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        HorizontalDivider(color = Color(0xFFF2C5D2))
                        Text("📍  GPS readings: ${samples.size}", color = darkBrown, fontWeight = FontWeight.SemiBold)
                        Text("🌼  Frames captured: ${frames.size}", color = darkBrown, fontWeight = FontWeight.SemiBold)
                        Text("📹  Video and metadata saved locally", color = darkBrown)
                        Text("☁️  Cloud status: $uploadStatus", color = darkBrown)
                    }
                }
                Button(modifier = Modifier.fillMaxWidth().height(54.dp),
                    onClick = { bundleExportLauncher.launch("pollinator_pathways_survey.zip") },
                    colors = ButtonDefaults.buttonColors(containerColor = yellow, contentColor = darkBrown),
                    shape = RoundedCornerShape(18.dp)) { Text("Save Survey ZIP", fontWeight = FontWeight.Bold) }
                OutlinedButton(modifier = Modifier.fillMaxWidth().height(52.dp),
                    onClick = { showSummary = false; surveyComplete = false; samples.clear(); frames.clear()
                        uploadStatus = "Not uploaded yet"; status = "Ready for your next survey" },
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = darkBrown)) {
                    Text("🐝  Start New Survey")
                }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFDCE7)),
                    shape = RoundedCornerShape(24.dp)) {
                    Box {
                        AndroidView(
                            modifier = Modifier.fillMaxWidth().height(if (isRecording || isProcessing) 330.dp else 245.dp),
                            factory = { ctx -> PreviewView(ctx).also { view ->
                                view.scaleType = PreviewView.ScaleType.FILL_CENTER
                                previewView = view
                                if (hasCameraPermission()) attachCameraPreview(view)
                            } },
                            update = { view -> previewView = view; if (hasCameraPermission()) attachCameraPreview(view) }
                        )
                        Card(modifier = Modifier.padding(10.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xD9552D36)),
                            shape = RoundedCornerShape(30.dp)) {
                            Text(when {
                                isRecording -> "🔴 Recording"
                                isProcessing -> "🌼 Processing survey"
                                surveyComplete -> "✨ Survey ready"
                                else -> "📷 Camera preview"
                            }, color = Color.White, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (isRecording || isProcessing) {
                    Card(colors = CardDefaults.cardColors(containerColor = cream), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("📍 GPS fixes: ${samples.size}", color = darkBrown, fontWeight = FontWeight.Bold)
                            Text("🌼 Frames: ${frames.size} (extracted after recording)", color = darkBrown)
                            Text(status, color = darkBrown, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Button(modifier = Modifier.fillMaxWidth().height(54.dp), enabled = isRecording,
                        onClick = { stopSurvey() }, colors = ButtonDefaults.buttonColors(containerColor = rose),
                        shape = RoundedCornerShape(18.dp)) {
                        Text("Stop Survey", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                } else if (surveyComplete) {
                    Card(colors = CardDefaults.cardColors(containerColor = cream), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("🌸 Recording complete!", fontWeight = FontWeight.Bold, color = darkBrown)
                            Text("GPS readings: ${samples.size}  •  Frames: ${frames.size}", color = darkBrown)
                            Text("Cloud upload: $uploadStatus", color = darkBrown)
                        }
                    }
                    Button(modifier = Modifier.fillMaxWidth().height(54.dp), enabled = !isUploading,
                        onClick = { uploadGpsDataToCloud() },
                        colors = ButtonDefaults.buttonColors(containerColor = yellow, contentColor = darkBrown),
                        shape = RoundedCornerShape(18.dp)) {
                        Text(if (isUploading) "Uploading to Cloud…" else "☁️  Upload to Cloud", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(modifier = Modifier.fillMaxWidth().height(52.dp), onClick = { showSummary = true },
                        shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = darkBrown)) {
                        Text("📋  View Summary")
                    }
                    OutlinedButton(modifier = Modifier.fillMaxWidth().height(48.dp),
                        onClick = { bundleExportLauncher.launch("pollinator_pathways_survey.zip") },
                        shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = darkBrown)) {
                        Text("Save Survey ZIP")
                    }
                } else {
                    Button(modifier = Modifier.fillMaxWidth().height(56.dp), enabled = !isProcessing,
                        onClick = {
                            if (hasLocationPermission() && hasCameraPermission()) {
                                if (cameraReady) startSurvey() else {
                                    pendingStart = true; previewView?.let { bindCamera(it) }; status = "Preparing camera…"
                                }
                            } else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.CAMERA))
                        }, colors = ButtonDefaults.buttonColors(containerColor = rose), shape = RoundedCornerShape(18.dp)) {
                        Text("🐝  Start Survey", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    Text("🌷 Walk through a green space while the app records video and GPS. Frames are extracted every 5 seconds.",
                        color = darkBrown, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                    Text("🌼     🐝     🌸     🌼", style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** Attach the current CameraX preview to the screen's PreviewView without rebinding
     * the camera use cases. Rebinding/unbindAll during a screen transition can finalize
     * an active video recording. */
    private fun attachCameraPreview(view: PreviewView) {
        val existingPreview = cameraPreview
        if (existingPreview != null) {
            existingPreview.setSurfaceProvider(view.surfaceProvider)
        } else if (!cameraReady) {
            bindCamera(view)
        }
    }

    private fun bindCamera(view: PreviewView) {
        if (!hasCameraPermission()) return
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.HD))
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                provider.unbindAll()
                provider.bindToLifecycle(this as LifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                cameraPreview = preview
                videoCapture = capture
                cameraReady = true
                status = "Camera ready — start a survey when you are at your sampling route"
                if (pendingStart && hasLocationPermission()) {
                    pendingStart = false
                    startSurvey()
                }
            } catch (e: Exception) {
                cameraReady = false
                pendingStart = false
                status = "Could not initialise camera: ${e.message ?: "unknown error"}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @Suppress("MissingPermission")
    private fun startSurvey() {
        if (isRecording || isProcessing) return
        if (!hasLocationPermission() || !hasCameraPermission()) {
            status = "Grant camera and location permissions first"
            return
        }
        val capture = videoCapture
        if (capture == null) {
            pendingStart = true
            previewView?.let { bindCamera(it) }
            status = "Preparing camera…"
            return
        }

        samples.clear()
        frames.clear()
        surveyComplete = false
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val base = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
        val surveyDir = File(base, "PollinatorPathways/survey_$stamp")
        if (!surveyDir.mkdirs() && !surveyDir.isDirectory) {
            status = "Could not create survey folder"
            return
        }
        currentSurveyDir = surveyDir
        val videoFile = File(surveyDir, "survey_$stamp.mp4")
        currentVideoFile = videoFile
        surveyStartMs = System.currentTimeMillis()

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000L)
            .setMinUpdateIntervalMillis(1_000L)
            .setMinUpdateDistanceMeters(0f)
            .build()
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { location: Location ->
                    samples.add(GpsSample(
                        timestampMs = location.time,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracyMeters = location.accuracy,
                        altitudeMeters = if (location.hasAltitude()) location.altitude else Double.NaN
                    ))
                }
                if (isRecording) status = "Survey recording — ${samples.size} GPS fixes"
            }
        }
        try {
            fusedClient.requestLocationUpdates(request, locationCallback!!, Looper.getMainLooper())
                .addOnFailureListener { error -> status = "GPS start failed: ${error.message}" }
            val outputOptions = FileOutputOptions.Builder(videoFile).build()
            activeRecording = capture.output.prepareRecording(this, outputOptions).start(
                ContextCompat.getMainExecutor(this)
            ) { event ->
                when (event) {
                    is VideoRecordEvent.Start -> {
                        surveyStartMs = System.currentTimeMillis()
                        isRecording = true
                        status = "Survey recording — walk steadily and keep the camera pointed at vegetation"
                    }
                    is VideoRecordEvent.Finalize -> {
                        activeRecording = null
                        if (event.hasError()) {
                            status = "Video recording failed (code ${event.error}); GPS fixes: ${samples.size}"
                            isRecording = false
                            stopGpsUpdates()
                        } else {
                            isRecording = false
                            stopGpsUpdates()
                            status = "Video saved — extracting frames every 5 seconds…"
                            extractFrames(videoFile, surveyStartMs, surveyDir, samples.toList())
                        }
                    }
                }
            }
        } catch (e: Exception) {
            stopGpsUpdates()
            isRecording = false
            status = "Could not start survey: ${e.message ?: "unknown error"}"
        }
    }

    private fun stopSurvey() {
        if (!isRecording) return
        isRecording = false
        status = "Stopping video…"
        activeRecording?.stop()
    }

    private fun stopGpsUpdates() {
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        locationCallback = null
    }

    private fun extractFrames(videoFile: File, recordingStartMs: Long, surveyDir: File, gpsSnapshot: List<GpsSample>) {
        isProcessing = true
        processingExecutor.execute {
            val newFrames = mutableListOf<FrameRecord>()
            var retriever: MediaMetadataRetriever? = null
            try {
                retriever = MediaMetadataRetriever()
                retriever.setDataSource(videoFile.absolutePath)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (durationMs <= 0L) error("Could not read video duration")
                val frameDir = File(surveyDir, "frames")
                if (!frameDir.mkdirs() && !frameDir.isDirectory) error("Could not create frames folder")
                var offset = 500L
                var id = 1
                while (offset < durationMs) {
                    val bitmap: Bitmap? = retriever.getFrameAtTime(offset * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST)
                    if (bitmap != null) {
                        val filename = "frame_%04d_%06dms.jpg".format(Locale.US, id, offset)
                        val imageFile = File(frameDir, filename)
                        FileOutputStream(imageFile).use { out ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                        }
                        bitmap.recycle()
                        val frameTimeMs = recordingStartMs + offset
                        val nearest = gpsSnapshot.minByOrNull { abs(it.timestampMs - frameTimeMs) }
                        newFrames.add(FrameRecord(
                            frameId = id,
                            timestampUtc = utc(frameTimeMs),
                            videoOffsetMs = offset,
                            latitude = nearest?.latitude,
                            longitude = nearest?.longitude,
                            accuracyMeters = nearest?.accuracyMeters,
                            gpsTimeDifferenceMs = nearest?.let { abs(it.timestampMs - frameTimeMs) },
                            imageFilename = filename
                        ))
                        id++
                    }
                    offset += FRAME_INTERVAL_MS
                }
                runOnUiThread {
                    frames.clear()
                    frames.addAll(newFrames)
                    isProcessing = false
                    surveyComplete = true
                    status = "Done — extracted ${newFrames.size} frames. Video and images saved in the survey folder."
                }
            } catch (e: Exception) {
                runOnUiThread {
                    isProcessing = false
                    status = "Frame extraction failed: ${e.message ?: "unknown error"}. Video is retained."
                }
            } finally {
                try { retriever?.release() } catch (_: Exception) { }
            }
        }
    }

    private fun uploadGpsDataToCloud() {
        if (isUploading) return
        if (samples.isEmpty()) {
            uploadStatus = "No GPS readings to upload"
            status = uploadStatus
            return
        }
        if (Config.API_URL.startsWith("PASTE_") || Config.UPLOAD_TOKEN.startsWith("PASTE_")) {
            uploadStatus = "AWS URL/token not configured in Config.kt"
            status = uploadStatus
            return
        }
        val surveyDir = currentSurveyDir
        if (surveyDir == null) {
            uploadStatus = "Survey folder is unavailable"
            status = uploadStatus
            return
        }

        isUploading = true
        uploadStatus = "Uploading GPS, frame metadata and images…"
        status = uploadStatus

        val surveyId = surveyDir.name
        val readingsSnapshot = samples.toList()
        val framesSnapshot = frames.toList()

        Thread {
            try {
                // 1. GPS readings as a single JSON document.
                val gpsPayload = JSONObject().apply {
                    put("type", "gps")
                    put("survey_id", surveyId)
                    put("user_id", userId)
                    put("readings", JSONArray().apply {
                        readingsSnapshot.forEach { sample ->
                            put(JSONObject().apply {
                                put("timestamp", utc(sample.timestampMs))
                                put("latitude", sample.latitude)
                                put("longitude", sample.longitude)
                                put("accuracy_m", sample.accuracyMeters.toDouble())
                                if (!sample.altitudeMeters.isNaN()) put("altitude_m", sample.altitudeMeters)
                            })
                        }
                    })
                }
                Api.post(gpsPayload)

                // 2. Frame metadata (including the GPS match for each frame).
                val metadataPayload = JSONObject().apply {
                    put("type", "frame_metadata")
                    put("survey_id", surveyId)
                    put("user_id", userId)
                    put("frames", JSONArray().apply {
                        framesSnapshot.forEach { frame ->
                            put(JSONObject().apply {
                                put("frame_id", frame.frameId)
                                put("timestamp_utc", frame.timestampUtc)
                                put("video_offset_ms", frame.videoOffsetMs)
                                if (frame.latitude != null) put("latitude", frame.latitude)
                                if (frame.longitude != null) put("longitude", frame.longitude)
                                if (frame.accuracyMeters != null) put("accuracy_m", frame.accuracyMeters.toDouble())
                                if (frame.gpsTimeDifferenceMs != null) put("gps_time_difference_ms", frame.gpsTimeDifferenceMs)
                                put("image_filename", frame.imageFilename)
                            })
                        }
                    })
                }
                Api.post(metadataPayload)

                // 3. Each JPG as its own request. The cloud analyses it on arrival (flower coverage + hex cell).
                val frameDir = File(surveyDir, "frames")
                var uploadedFrames = 0
                framesSnapshot.forEach { frame ->
                    val imageFile = File(frameDir, frame.imageFilename)
                    if (!imageFile.exists()) throw IllegalStateException("Frame image missing: ${frame.imageFilename}")
                    val encoded = android.util.Base64.encodeToString(imageFile.readBytes(), android.util.Base64.NO_WRAP)
                    val framePayload = JSONObject().apply {
                        put("type", "frame")
                        put("survey_id", surveyId)
                        put("user_id", userId)
                        put("filename", frame.imageFilename)
                        put("image_base64", encoded)
                        put("content_type", "image/jpeg")
                        put("frame_id", frame.frameId)
                        put("timestamp_utc", frame.timestampUtc)
                        if (frame.latitude != null) put("latitude", frame.latitude)
                        if (frame.longitude != null) put("longitude", frame.longitude)
                        if (frame.accuracyMeters != null) put("accuracy_m", frame.accuracyMeters.toDouble())
                        if (frame.gpsTimeDifferenceMs != null) put("gps_time_difference_ms", frame.gpsTimeDifferenceMs)
                    }
                    Api.post(framePayload)
                    uploadedFrames++
                    runOnUiThread {
                        uploadStatus = "Uploading frames… $uploadedFrames/${framesSnapshot.size}"
                        status = uploadStatus
                    }
                }

                // 4. Tell the cloud the survey is finished: it merges all users' surveys and updates the map.
                runOnUiThread { uploadStatus = "Updating the map…"; status = uploadStatus }
                val done = Api.post(JSONObject().apply {
                    put("type", "survey_complete"); put("survey_id", surveyId); put("user_id", userId)
                })
                val cells = done.optJSONArray("cells") ?: JSONArray()
                val touched = (0 until cells.length()).map { cells.getJSONObject(it) }
                val summary = touched.joinToString("; ") { "${it.getString("park")} is now a ${it.getString("tier")}" }
                val awarded = awardMissionPoints(touched.map { it.getString("park") })

                runOnUiThread {
                    isUploading = false
                    uploadStatus = "Uploaded ✓ ${framesSnapshot.size} frames analysed. " +
                        (if (summary.isNotEmpty()) "Map updated: $summary. " else "") +
                        (if (awarded > 0) "🐝 +$awarded bee points!" else "")
                    status = uploadStatus
                }
            } catch (e: Exception) {
                runOnUiThread {
                    isUploading = false
                    uploadStatus = "Upload failed: ${e.message ?: "network error"}"
                    status = uploadStatus
                }
            }
        }.start()
    }

    /** Award the points of any remembered mission whose park was just surveyed. */
    private fun awardMissionPoints(parks: List<String>): Int {
        val missions = prefs.getStringSet("mission_parks", emptySet()) ?: emptySet()
        var gained = 0
        val remaining = missions.toMutableSet()
        missions.forEach { entry ->
            val name = entry.substringBeforeLast("|"); val pts = entry.substringAfterLast("|").toIntOrNull() ?: 0
            if (parks.contains(name)) { gained += pts; remaining.remove(entry) }
        }
        if (gained > 0) prefs.edit().putInt("bee_points", prefs.getInt("bee_points", 0) + gained)
            .putStringSet("mission_parks", remaining).apply()
        return gained
    }

    private fun exportGpsCsv(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.write("sample_id,timestamp_utc,latitude,longitude,accuracy_m,altitude_m\n")
                samples.forEachIndexed { index, sample ->
                    writer.write("${index + 1},${utc(sample.timestampMs)},${sample.latitude},${sample.longitude},${sample.accuracyMeters},${sample.altitudeMeters}\n")
                }
            } ?: error("Could not open selected file")
            status = "Exported ${samples.size} GPS readings"
        } catch (e: Exception) { status = "GPS CSV export failed: ${e.message}" }
    }

    private fun exportFramesCsv(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.write("frame_id,timestamp_utc,video_offset_ms,latitude,longitude,accuracy_m,gps_time_difference_ms,image_filename\n")
                frames.forEach { frame ->
                    writer.write("${frame.frameId},${frame.timestampUtc},${frame.videoOffsetMs},${frame.latitude ?: ""},${frame.longitude ?: ""},${frame.accuracyMeters ?: ""},${frame.gpsTimeDifferenceMs ?: ""},${frame.imageFilename}\n")
                }
            } ?: error("Could not open selected file")
            status = "Exported ${frames.size} frame records"
        } catch (e: Exception) { status = "Frame CSV export failed: ${e.message}" }
    }

    private fun exportSurveyZip(uri: Uri) {
        val dir = currentSurveyDir
        if (dir == null || !dir.exists()) {
            status = "Survey files were not found"
            return
        }
        try {
            contentResolver.openOutputStream(uri)?.use { raw ->
                ZipOutputStream(raw.buffered()).use { zip ->
                    dir.walkTopDown().filter { it.isFile }.forEach { file ->
                        val relative = file.relativeTo(dir).invariantSeparatorsPath
                        zip.putNextEntry(ZipEntry("${dir.name}/$relative"))
                        file.inputStream().use { input -> input.copyTo(zip) }
                        zip.closeEntry()
                    }
                    zip.putNextEntry(ZipEntry("${dir.name}/gps_readings.csv"))
                    zip.write(buildString {
                        append("sample_id,timestamp_utc,latitude,longitude,accuracy_m,altitude_m\n")
                        samples.forEachIndexed { index, sample ->
                            append("${index + 1},${utc(sample.timestampMs)},${sample.latitude},${sample.longitude},${sample.accuracyMeters},${sample.altitudeMeters}\n")
                        }
                    }.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry("${dir.name}/frame_metadata.csv"))
                    zip.write(buildString {
                        append("frame_id,timestamp_utc,video_offset_ms,latitude,longitude,accuracy_m,gps_time_difference_ms,image_filename\n")
                        frames.forEach { frame ->
                            append("${frame.frameId},${frame.timestampUtc},${frame.videoOffsetMs},${frame.latitude ?: ""},${frame.longitude ?: ""},${frame.accuracyMeters ?: ""},${frame.gpsTimeDifferenceMs ?: ""},${frame.imageFilename}\n")
                        }
                    }.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
            } ?: error("Could not open selected file")
            status = "Survey ZIP exported — includes video, frames and metadata CSVs"
        } catch (e: Exception) {
            status = "ZIP export failed: ${e.message ?: "unknown error"}"
        }
    }

    override fun onDestroy() {
        stopGpsUpdates()
        activeRecording?.close()
        processingExecutor.shutdown()
        super.onDestroy()
    }
}
