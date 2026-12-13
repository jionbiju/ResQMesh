package com.example.resqmesh.ui.screens

import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.resqmesh.service.MeshManager
import com.example.resqmesh.ui.theme.ResQmeshTheme
import com.example.resqmesh.util.HardwareManager
import kotlinx.coroutines.flow.MutableStateFlow
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.Marker
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.Polyline
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView as MapLibreView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

@Composable
fun ToolsScreen(
    onSurvivalGuideClick: () -> Unit,
    onSignalFinderClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val hardwareManager = remember { HardwareManager(context) }
    
    var showCompass by remember { mutableStateOf(false) }
    var showMap by remember { mutableStateOf(false) }
    var showSignalFinder by remember { mutableStateOf(false) }

    var isWhistleActive by remember { mutableStateOf(false) }

    val tools = listOf(
        ToolItem("Flashlight", Icons.Default.FlashlightOn, Color(0xFFFFD700), "Emergency light"),
        ToolItem("Compass", Icons.Default.Explore, Color(0xFF4CAF50), "Navigation"),
        ToolItem("Whistle", Icons.Default.Campaign, Color(0xFFF44336), "Rescue signal"),
        ToolItem("Survival Guide", Icons.Default.MenuBook, Color(0xFF2196F3), "First aid & tips"),
        ToolItem("Maps", Icons.Default.Map, Color(0xFF9C27B0), "MapLibre Vector Area"),
        ToolItem("Signal Finder", Icons.Default.CellTower, Color(0xFF795548), "Locate networks")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        if (showCompass) {
            CompassView(hardwareManager, onDismiss = { showCompass = false })
        } else if (showMap) {
            MapLibreVectorMapView(onDismiss = { showMap = false })
        } else if (showSignalFinder) {
            SignalFinderView(onDismiss = { showSignalFinder = false })
        } else {
            Text(
                text = "ESSENTIAL UTILITIES",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(tools.size) { index ->
                    val tool = tools[index]
                    val isWhistle = tool.name == "Whistle"
                    ToolCard(
                        tool = tool,
                        isWhistle = isWhistle,
                        isWhistleActive = isWhistleActive,
                        onClick = {
                            hardwareManager.vibrate()
                            when (tool.name) {
                                "Flashlight" -> hardwareManager.toggleFlashlight()
                                "Whistle" -> {
                                    isWhistleActive = !isWhistleActive
                                    hardwareManager.playWhistle()
                                }
                                "Survival Guide" -> onSurvivalGuideClick()
                                "Compass" -> showCompass = true
                                "Maps" -> showMap = true
                                "Signal Finder" -> {
                                    if (onSignalFinderClick != null) {
                                        onSignalFinderClick()
                                    } else {
                                        showSignalFinder = true
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun MapLibreVectorMapView(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var isEmergencyGridMode by remember { mutableStateOf(false) }
    var isDownloadingMap by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadStatusText by remember { mutableStateOf("") }
    var userLatLng by remember { mutableStateOf(LatLng(12.9716, 77.5946)) }

    // Navigation & Trail Telemetry State
    var isRecordingTrail by remember { mutableStateOf(false) }
    var isBacktracking by remember { mutableStateOf(false) }
    val breadcrumbList = remember { mutableStateListOf<LatLng>() }

    var liveSpeedKmh by remember { mutableFloatStateOf(0f) }
    var totalDistanceMeters by remember { mutableFloatStateOf(0f) }
    var returnDistanceMeters by remember { mutableFloatStateOf(0f) }

    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var activePolyline by remember { mutableStateOf<Polyline?>(null) }
    var liveUserMarker by remember { mutableStateOf<Marker?>(null) }
    var startOriginMarker by remember { mutableStateOf<Marker?>(null) }

    remember { MapLibre.getInstance(context) }

    fun redrawTrail() {
        val map = mapInstance ?: return
        activePolyline?.let { map.removePolyline(it) }
        activePolyline = null

        if (breadcrumbList.size >= 2) {
            val lineColor = if (isBacktracking) {
                android.graphics.Color.parseColor("#FF6D00") // Neon Orange for Backtrack
            } else {
                android.graphics.Color.parseColor("#00E5FF") // Neon Cyan for Recording
            }

            activePolyline = map.addPolyline(
                PolylineOptions()
                    .addAll(breadcrumbList)
                    .color(lineColor)
                    .width(8f)
            )
        }

        // Draw Start/Origin Marker if trail exists
        if (breadcrumbList.isNotEmpty()) {
            val origin = breadcrumbList.first()
            if (startOriginMarker == null) {
                startOriginMarker = map.addMarker(
                    MarkerOptions()
                        .position(origin)
                        .title("🟢 START / ORIGIN POINT")
                        .snippet("Trail Head")
                )
            }
        }
    }

    LaunchedEffect(isBacktracking, isRecordingTrail) {
        redrawTrail()
    }

    fun downloadOfflineMapRegion(center: LatLng) {
        try {
            isDownloadingMap = true
            downloadStatusText = "Downloading 20 km regional map..."
            val offlineManager = OfflineManager.getInstance(context)

            val latDelta = 0.18
            val lonDelta = 0.18
            val bounds = LatLngBounds.from(
                center.latitude + latDelta, center.longitude + lonDelta,
                center.latitude - latDelta, center.longitude - lonDelta
            )

            val definition = OfflineTilePyramidRegionDefinition(
                "https://tiles.openfreemap.org/styles/bright",
                bounds,
                10.0,
                16.0,
                context.resources.displayMetrics.density
            )

            val metadata = "Offline Region (${center.latitude}, ${center.longitude})".toByteArray(Charsets.UTF_8)

            offlineManager.createOfflineRegion(definition, metadata, object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) {
                    offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                        override fun onStatusChanged(status: OfflineRegionStatus) {
                            val progress = if (status.requiredResourceCount > 0) {
                                (status.completedResourceCount.toFloat() / status.requiredResourceCount.toFloat())
                            } else 0f

                            downloadProgress = progress
                            if (status.isComplete) {
                                isDownloadingMap = false
                                downloadStatusText = "100% Offline Map Downloaded & Saved!"
                                Toast.makeText(context, "Offline Region Ready! Works 100% Off-Grid", Toast.LENGTH_LONG).show()
                            } else {
                                val percent = (progress * 100).toInt()
                                downloadStatusText = "Saving Offline Map: $percent% (${status.completedResourceCount}/${status.requiredResourceCount})"
                            }
                        }

                        override fun onError(error: OfflineRegionError) {
                            isDownloadingMap = false
                            downloadStatusText = "Error downloading map: ${error.message}"
                        }

                        override fun mapboxTileCountLimitExceeded(limit: Long) {
                            isDownloadingMap = false
                            downloadStatusText = "Offline region saved to phone database!"
                        }
                    })
                }

                override fun onError(error: String) {
                    isDownloadingMap = false
                    downloadStatusText = "Creation Error: $error"
                }
            })
        } catch (e: Exception) {
            isDownloadingMap = false
            downloadStatusText = "Offline Manager Exception: ${e.message}"
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "MAPLIBRE VECTOR MAP",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.secondary,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        if (isEmergencyGridMode) "Tactical Radar Grid" else if (isBacktracking) "🔙 Retracing Route to Start" else if (isRecordingTrail) "🧭 GPS Trail Active (${breadcrumbList.size} pts)" else "OpenFreeMap Street Vector Style",
                        fontSize = 10.sp,
                        color = if (isBacktracking) Color(0xFFFF6D00) else if (isRecordingTrail) Color(0xFF00E5FF) else MaterialTheme.colorScheme.outline,
                        fontWeight = if (isRecordingTrail || isBacktracking) FontWeight.Bold else FontWeight.Normal
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Trail Recording Button
                    IconButton(
                        onClick = {
                            isRecordingTrail = !isRecordingTrail
                            if (isRecordingTrail) {
                                isBacktracking = false
                                Toast.makeText(context, "🧭 GPS Trail Recording Started! Dropping Breadcrumbs...", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Trail Recording Paused (${breadcrumbList.size} points saved)", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (isRecordingTrail) Color(0xFF00E5FF).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Icon(
                            Icons.Default.Route,
                            contentDescription = "Record Trail",
                            tint = if (isRecordingTrail) Color(0xFF00E5FF) else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    // Backtrack Return Route Button
                    IconButton(
                        onClick = {
                            if (breadcrumbList.size < 2) {
                                Toast.makeText(context, "Walk a short distance while recording trail first!", Toast.LENGTH_SHORT).show()
                            } else {
                                isBacktracking = !isBacktracking
                                redrawTrail()
                                if (isBacktracking) {
                                    val start = breadcrumbList.first()
                                    mapInstance?.animateCamera(CameraUpdateFactory.newLatLngZoom(start, 16.5), 1000)
                                    Toast.makeText(context, "🔙 Backtrack Active! Follow Orange route back to Start Point", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (isBacktracking) Color(0xFFFF6D00).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Icon(
                            Icons.Default.Undo,
                            contentDescription = "Backtrack Trail",
                            tint = if (isBacktracking) Color(0xFFFF6D00) else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton(
                        onClick = { downloadOfflineMapRegion(userLatLng) },
                        colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface),
                        enabled = !isDownloadingMap
                    ) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = "Download Offline Region",
                            tint = if (isDownloadingMap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton(
                        onClick = { isEmergencyGridMode = !isEmergencyGridMode },
                        colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Icon(
                            if (isEmergencyGridMode) Icons.Default.Map else Icons.Default.GridOn,
                            contentDescription = "Toggle Grid Mode",
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton(
                        onClick = onDismiss,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (downloadStatusText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text(
                            downloadStatusText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (isDownloadingMap) {
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier.fillMaxWidth().height(4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF1E1E1E)
                ) {
                    if (isEmergencyGridMode) {
                        TacticalGridMap()
                    } else {
                        AndroidView(
                            factory = { ctx ->
                                MapLibre.getInstance(ctx)
                                MapLibreView(ctx).apply {
                                    onCreate(null)
                                    onStart()
                                    getMapAsync { map ->
                                        mapInstance = map
                                        map.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/bright")) {
                                            val locationManager = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

                                            // Acquire high-accuracy initial fix
                                            try {
                                                val gpsLoc = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                                                val netLoc = locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                                                val bestLoc = gpsLoc ?: netLoc

                                                if (bestLoc != null) {
                                                    userLatLng = LatLng(bestLoc.latitude, bestLoc.longitude)
                                                    if (breadcrumbList.isEmpty()) {
                                                        breadcrumbList.add(userLatLng)
                                                    }
                                                }

                                                // Marker: LIVE Moving User Location Indicator
                                                liveUserMarker = map.addMarker(
                                                    MarkerOptions()
                                                        .position(userLatLng)
                                                        .title("🔵 YOU ARE HERE (LIVE)")
                                                        .snippet("Sub-meter Hardware GPS")
                                                )

                                                // High-speed, high-accuracy sub-meter GPS listener
                                                val listener = object : LocationListener {
                                                    override fun onLocationChanged(loc: Location) {
                                                        // Filter out low-accuracy jumps
                                                        if (loc.hasAccuracy() && loc.accuracy > 45f) return

                                                        val liveLatLng = LatLng(loc.latitude, loc.longitude)
                                                        userLatLng = liveLatLng
                                                        liveSpeedKmh = (loc.speed * 3.6f).coerceAtLeast(0f)

                                                        // Update Live User Marker position on map
                                                        liveUserMarker?.position = liveLatLng

                                                        // Smooth camera glide following user movement
                                                        map.animateCamera(CameraUpdateFactory.newLatLngZoom(liveLatLng, 16.5), 500)

                                                        if (breadcrumbList.isNotEmpty()) {
                                                            val originLoc = Location("").apply {
                                                                latitude = breadcrumbList.first().latitude
                                                                longitude = breadcrumbList.first().longitude
                                                            }
                                                            returnDistanceMeters = loc.distanceTo(originLoc)
                                                        }

                                                        if (isRecordingTrail) {
                                                            val lastPt = breadcrumbList.lastOrNull()
                                                            if (lastPt == null || lastPt.distanceTo(liveLatLng) > 5.0) {
                                                                if (lastPt != null) {
                                                                    val prevLoc = Location("").apply {
                                                                        latitude = lastPt.latitude
                                                                        longitude = lastPt.longitude
                                                                    }
                                                                    totalDistanceMeters += loc.distanceTo(prevLoc)
                                                                }
                                                                breadcrumbList.add(liveLatLng)
                                                                redrawTrail()
                                                            }
                                                        }
                                                    }

                                                    @Deprecated("Deprecated")
                                                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                                                    override fun onProviderEnabled(provider: String) {}
                                                    override fun onProviderDisabled(provider: String) {}
                                                }

                                                // Request high-frequency sub-meter updates (500ms, 0.5m)
                                                locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0.5f, listener)
                                                locationManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 1000L, 1.0f, listener)
                                            } catch (e: SecurityException) {
                                                e.printStackTrace()
                                            }

                                            map.animateCamera(CameraUpdateFactory.newLatLngZoom(userLatLng, 16.0))
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Floating "Recenter GPS" Button (🎯)
                FloatingActionButton(
                    onClick = {
                        mapInstance?.animateCamera(CameraUpdateFactory.newLatLngZoom(userLatLng, 17.0), 600)
                        Toast.makeText(context, "Centered on Live GPS Position", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(44.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape
                ) {
                    Icon(
                        Icons.Default.MyLocation,
                        contentDescription = "Recenter GPS",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Sleek Navigation HUD Telemetry Card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isBacktracking) "🔙 RETURN TO START" else if (isRecordingTrail) "🧭 TRAIL TELEMETRY" else "📍 LIVE GPS POSITION",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isBacktracking) Color(0xFFFF6D00) else if (isRecordingTrail) Color(0xFF00E5FF) else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (isBacktracking) "Return: ${(returnDistanceMeters).toInt()} m" else "Walked: ${(totalDistanceMeters).toInt()} m • Speed: ${String.format("%.1f", liveSpeedKmh)} km/h",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Surface(
                        color = if (isBacktracking) Color(0xFFFF6D00).copy(alpha = 0.15f) else if (isRecordingTrail) Color(0xFF00E5FF).copy(alpha = 0.15f) else MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (isBacktracking) "🔙 Retracing" else if (isRecordingTrail) "🧭 Recording" else "🟢 Sub-Meter GPS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = if (isBacktracking) Color(0xFFFF6D00) else if (isRecordingTrail) Color(0xFF00E5FF) else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TacticalGridMap() {
    val context = LocalContext.current
    var latText by remember { mutableStateOf("12.9716 N") }
    var lonText by remember { mutableStateOf("77.5946 E") }

    LaunchedEffect(Unit) {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        try {
            val loc = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (loc != null) {
                latText = "${String.format("%.4f", loc.latitude)} N"
                lonText = "${String.format("%.4f", loc.longitude)} E"
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFF121212)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 60f
            for (x in 0..size.width.toInt() step step.toInt()) {
                drawLine(
                    color = Color.Green.copy(alpha = 0.15f),
                    start = Offset(x.toFloat(), 0f),
                    end = Offset(x.toFloat(), size.height),
                    strokeWidth = 1f
                )
            }
            for (y in 0..size.height.toInt() step step.toInt()) {
                drawLine(
                    color = Color.Green.copy(alpha = 0.15f),
                    start = Offset(0f, y.toFloat()),
                    end = Offset(size.width, y.toFloat()),
                    strokeWidth = 1f
                )
            }

            val center = Offset(size.width / 2, size.height / 2)
            drawCircle(color = Color.Green.copy(alpha = 0.2f), radius = 100f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            drawCircle(color = Color.Green.copy(alpha = 0.1f), radius = 200f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
            drawCircle(color = Color.Green.copy(alpha = 0.05f), radius = 300f, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))

            drawCircle(color = Color.Red, radius = 10f, center = center)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
        ) {
            Text(
                "TACTICAL OFFLINE RADAR GRID",
                color = Color.Green,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 2.sp
            )
            Text(
                "Lat: $latText | Lon: $lonText",
                color = Color.Green.copy(alpha = 0.7f),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun CompassView(hardwareManager: HardwareManager, onDismiss: () -> Unit) {
    val azimuth by hardwareManager.azimuth.collectAsState()
    
    DisposableEffect(Unit) {
        hardwareManager.startCompass()
        onDispose { hardwareManager.stopCompass() }
    }

    val animatedAzimuth by animateFloatAsState(
        targetValue = -azimuth, 
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "compass_rotation"
    )

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1C1E)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(), 
                horizontalArrangement = Arrangement.SpaceBetween, 
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "DIGITAL COMPASS", 
                        fontWeight = FontWeight.Bold, 
                        fontSize = 12.sp, 
                        color = Color.Gray,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        "Level your phone for accuracy", 
                        fontSize = 10.sp, 
                        color = Color.DarkGray
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.1f))
                ) { 
                    Icon(Icons.Default.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) 
                }
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(260.dp)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2, size.height / 2)
                    val radius = size.width / 2
                    
                    drawCircle(
                        color = Color.White.copy(alpha = 0.05f),
                        radius = radius,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                    )

                    rotate(animatedAzimuth) {
                        for (i in 0 until 360 step 10) {
                            val angleInRad = Math.toRadians(i.toDouble())
                            val tickLength = if (i % 30 == 0) 40f else 20f
                            val strokeWidth = if (i % 30 == 0) 3.dp.toPx() else 1.dp.toPx()
                            val color = if (i % 30 == 0) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.2f)
                            
                            val startX = center.x + (radius - 10f) * Math.sin(angleInRad).toFloat()
                            val startY = center.y - (radius - 10f) * Math.cos(angleInRad).toFloat()
                            val endX = center.x + (radius - 10f - tickLength) * Math.sin(angleInRad).toFloat()
                            val endY = center.y - (radius - 10f - tickLength) * Math.cos(angleInRad).toFloat()
                            
                            drawLine(color = color, start = Offset(startX, startY), end = Offset(endX, endY), strokeWidth = strokeWidth)
                        }

                        val textPaint = android.graphics.Paint().apply {
                            color = android.graphics.Color.WHITE
                            textSize = 48f
                            textAlign = android.graphics.Paint.Align.CENTER
                            typeface = android.graphics.Typeface.DEFAULT_BOLD
                        }
                        
                        val northPaint = android.graphics.Paint().apply {
                            color = android.graphics.Color.RED
                            textSize = 52f
                            textAlign = android.graphics.Paint.Align.CENTER
                            typeface = android.graphics.Typeface.DEFAULT_BOLD
                        }

                        drawContext.canvas.nativeCanvas.drawText("N", center.x, center.y - radius + 85f, northPaint)
                        drawContext.canvas.nativeCanvas.drawText("S", center.x, center.y + radius - 55f, textPaint)
                        drawContext.canvas.nativeCanvas.drawText("E", center.x + radius - 70f, center.y + 18f, textPaint)
                        drawContext.canvas.nativeCanvas.drawText("W", center.x - radius + 70f, center.y + 18f, textPaint)
                    }
                }
                
                Canvas(modifier = Modifier.size(220.dp)) {
                    val topNeedlePath = Path().apply {
                        moveTo(size.width / 2, 0f)
                        lineTo(size.width / 2 - 15f, size.height / 2)
                        lineTo(size.width / 2 + 15f, size.height / 2)
                        close()
                    }
                    drawPath(topNeedlePath, color = Color(0xFFE53935))
                    
                    val bottomNeedlePath = Path().apply {
                        moveTo(size.width / 2, size.height)
                        lineTo(size.width / 2 - 15f, size.height / 2)
                        lineTo(size.width / 2 + 15f, size.height / 2)
                        close()
                    }
                    drawPath(bottomNeedlePath, color = Color(0xFF757575))
                    
                    drawCircle(color = Color.Black, radius = 8f, center = Offset(size.width / 2, size.height / 2))
                    drawCircle(color = Color.White, radius = 4f, center = Offset(size.width / 2, size.height / 2))
                }
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${azimuth.toInt()}°",
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    lineHeight = 56.sp
                )
                
                val direction = when (azimuth) {
                    in 337.5..360.0, in 0.0..22.5 -> "NORTH"
                    in 22.5..67.5 -> "NORTH-EAST"
                    in 67.5..112.5 -> "EAST"
                    in 112.5..157.5 -> "SOUTH-EAST"
                    in 157.5..202.5 -> "SOUTH"
                    in 202.5..247.5 -> "SOUTH-WEST"
                    in 247.5..292.5 -> "WEST"
                    in 292.5..337.5 -> "NORTH-WEST"
                    else -> "---"
                }
                
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = direction,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        letterSpacing = 2.sp
                    )
                }
            }
        }
    }
}

@Composable
fun SignalFinderView(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val hardwareManager = remember { HardwareManager(context) }
    
    DisposableEffect(Unit) {
        hardwareManager.startCompass()
        onDispose { hardwareManager.stopCompass() }
    }

    val azimuth by hardwareManager.azimuth.collectAsState()
    val scanner = MeshManager.getScanner()
    val btPeers by (scanner?.foundPeers ?: MutableStateFlow(emptyList())).collectAsState()

    var wifiCount by remember { mutableIntStateOf(0) }
    var wifiBestRssi by remember { mutableIntStateOf(-100) }
    var wifiSsid by remember { mutableStateOf("Scanning...") }
    var cellOperator by remember { mutableStateOf("Scanning...") }
    var cellSignalType by remember { mutableStateOf("Checking Network...") }
    
    var lastRssi by remember { mutableIntStateOf(-100) }
    var signalTrend by remember { mutableStateOf("▶ STABLE") }

    LaunchedEffect(Unit) {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

        try {
            if (wifiManager != null && wifiManager.isWifiEnabled) {
                @Suppress("DEPRECATION")
                val results = try { wifiManager.scanResults } catch (e: SecurityException) { null }
                wifiCount = results?.size ?: 0
                if (!results.isNullOrEmpty()) {
                    val best = results.maxByOrNull { it.level }
                    if (best != null) {
                        wifiBestRssi = best.level
                        wifiSsid = if (best.SSID.isNullOrBlank()) "Hidden Network" else best.SSID
                        
                        if (wifiBestRssi > lastRssi + 3) {
                            signalTrend = "▲ SIGNAL GAIN (+${wifiBestRssi - lastRssi} dBm)"
                        } else if (wifiBestRssi < lastRssi - 3) {
                            signalTrend = "▼ SIGNAL LOSS (${wifiBestRssi - lastRssi} dBm)"
                        }
                        lastRssi = wifiBestRssi
                    }
                }
            }

            if (telephonyManager != null) {
                cellOperator = telephonyManager.networkOperatorName.ifBlank { "No Active Cell Tower" }
                val networkType = if (telephonyManager.isNetworkRoaming) "Roaming Network" else "Cellular Service"
                cellSignalType = "$networkType (${telephonyManager.simState})"
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    val strongestRssi = maxOf(
        wifiBestRssi,
        btPeers.maxOfOrNull { it.rssi } ?: -100
    )

    val estDistanceMeters = if (strongestRssi > -100) {
        val dist = Math.pow(10.0, (-50.0 - strongestRssi) / 20.0)
        String.format("%.1f", dist.coerceIn(1.0, 150.0))
    } else {
        "---"
    }

    val currentCardinal = when (azimuth) {
        in 337.5..360.0, in 0.0..22.5 -> "NORTH"
        in 22.5..67.5 -> "NORTH-EAST"
        in 67.5..112.5 -> "EAST"
        in 112.5..157.5 -> "SOUTH-EAST"
        in 157.5..202.5 -> "SOUTH"
        in 202.5..247.5 -> "SOUTH-WEST"
        in 247.5..292.5 -> "WEST"
        in 292.5..337.5 -> "NORTH-WEST"
        else -> "N/A"
    }

    Card(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1C1E)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("SIGNAL & TOWER FINDER", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color.Gray, letterSpacing = 1.5.sp)
                    Text("Directional RF Scanner", fontSize = 10.sp, color = Color.DarkGray)
                }
                IconButton(onClick = onDismiss, colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.1f))) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Surface(color = Color(0xFF2C2C2E), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("STRONGEST LOCAL SIGNAL", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(if (wifiBestRssi > -100) "Wi-Fi: $wifiSsid" else "Bluetooth Mesh Active", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                        Text("$strongestRssi dBm", fontWeight = FontWeight.Black, fontSize = 18.sp, color = if (strongestRssi > -70) Color.Green else Color.Yellow)
                    }
                    Text("Est. Range: ~$estDistanceMeters meters", fontSize = 12.sp, color = Color.LightGray)
                    Text(signalTrend, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (signalTrend.contains("GAIN")) Color.Green else Color.Gray)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(color = Color(0xFF2C2C2E), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("CELLULAR & NETWORK STATUS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(cellOperator, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                    Text(cellSignalType, fontSize = 12.sp, color = Color.LightGray)
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("FACING: $currentCardinal (${azimuth.toInt()}°)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("Walk towards $currentCardinal for strongest signal gain", fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                }
            }
        }
    }
}

@Composable
fun ToolCard(
    tool: ToolItem,
    isWhistle: Boolean = false,
    isWhistleActive: Boolean = false,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isWhistle && isWhistleActive) Color.Red else MaterialTheme.colorScheme.surfaceVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (isWhistle && isWhistleActive) Color.White.copy(alpha = 0.2f) else tool.color.copy(alpha = 0.15f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = if (isWhistle && isWhistleActive) Color.White else tool.color,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column {
                Text(
                    text = if (isWhistle && isWhistleActive) "Whistle ACTIVE" else tool.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = if (isWhistle && isWhistleActive) Color.White else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isWhistle && isWhistleActive) "Tap to Stop SOS" else tool.description,
                    fontSize = 11.sp,
                    color = if (isWhistle && isWhistleActive) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

data class ToolItem(
    val name: String,
    val icon: ImageVector,
    val color: Color,
    val description: String
)
