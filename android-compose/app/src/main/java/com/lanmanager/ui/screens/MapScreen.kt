package com.lanmanager.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun MapScreen(
    devices: List<NetworkDevice>,
    focusedDevice: NetworkDevice?,
    isAdmin: Boolean,
    isMikroTikConfigured: Boolean = true,
    onSelectDevice: (NetworkDevice) -> Unit,
    onUpdateDeviceLocation: (String, Double, Double) -> Unit,
    onNavigateSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAllDevices by remember { mutableStateOf(true) }
    var currentMapType by remember { mutableStateOf(MapType.SATELLITE) }

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasLocationPermission = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    val defaultLatLng = LatLng(31.9539, 35.9106)
    val targetLatLng = if (focusedDevice != null) {
        LatLng(focusedDevice.latitude, focusedDevice.longitude)
    } else defaultLatLng

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(targetLatLng, 17f)
    }

    LaunchedEffect(focusedDevice?.id, focusedDevice?.latitude, focusedDevice?.longitude) {
        if (focusedDevice != null) {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(focusedDevice.latitude, focusedDevice.longitude),
                    17f
                )
            )
        }
    }

    // Manual coordinate editing state for selected device
    var inputLat by remember { mutableStateOf(focusedDevice?.latitude?.toString() ?: "31.9539") }
    var inputLng by remember { mutableStateOf(focusedDevice?.longitude?.toString() ?: "35.9106") }
    var geoFeedbackMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(focusedDevice?.id) {
        if (focusedDevice != null) {
            inputLat = "%.6f".format(Locale.US, focusedDevice.latitude)
            inputLng = "%.6f".format(Locale.US, focusedDevice.longitude)
        }
    }

    val visibleDevices = if (showAllDevices) devices else (focusedDevice?.let { listOf(it) } ?: emptyList())

    var phoneLocation by remember { mutableStateOf<LatLng?>(null) }

    fun distributeDevicesAroundCurrentGps(currentLat: Double, currentLng: Double) {
        val offsets = listOf(
            Pair(0.00015, 0.00018),
            Pair(-0.00018, 0.00012),
            Pair(0.00022, -0.00015),
            Pair(-0.00014, -0.00020),
            Pair(0.00028, 0.00008),
            Pair(-0.00008, 0.00025),
            Pair(0.00010, -0.00028)
        )
        devices.forEachIndexed { index, dev ->
            val (dLat, dLng) = offsets[index % offsets.size]
            val factor = 1.0 + (index / offsets.size) * 0.4
            onUpdateDeviceLocation(dev.id, currentLat + dLat * factor, currentLng + dLng * factor)
        }
    }

    fun captureCurrentGps() {
        if (!hasLocationPermission) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }

        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val loc: Location? = try {
            lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (_: SecurityException) {
            null
        }

        if (loc != null) {
            val lat = loc.latitude
            val lng = loc.longitude
            phoneLocation = LatLng(lat, lng)
            inputLat = "%.6f".format(Locale.US, lat)
            inputLng = "%.6f".format(Locale.US, lng)

            // Center camera immediately on phone location
            scope.launch {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), 18f)
                )
            }

            if (focusedDevice != null) {
                onUpdateDeviceLocation(focusedDevice.id, lat, lng)
            }
            // Automatically distribute the rest of devices around user's real phone location
            distributeDevicesAroundCurrentGps(lat, lng)
            geoFeedbackMessage = "تم تحديد موقع الهاتف بدقة وتوزيع أجهزة الشبكة في محيط موقعك الفعلي!"
        } else {
            geoFeedbackMessage = "تعذر الحصول على إشارة GPS، تأكد من تشغيل الموقع الجغرافي بالهاتف"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Feedback message banner
        AnimatedVisibility(visible = geoFeedbackMessage != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = geoFeedbackMessage ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    IconButton(onClick = { geoFeedbackMessage = null }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "خريطة الأجهزة (قمر صناعي)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "تتبع ومزامنة مواقع الأجهزة بدقة",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Satellite / Hybrid / Normal Map Type Toggle
                FilledTonalButton(
                    onClick = {
                        currentMapType = when (currentMapType) {
                            MapType.SATELLITE -> MapType.HYBRID
                            MapType.HYBRID -> MapType.NORMAL
                            else -> MapType.SATELLITE
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Layers, contentDescription = "نوع الخريطة", modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when (currentMapType) {
                            MapType.SATELLITE -> "قمر صناعي"
                            MapType.HYBRID -> "هجين"
                            else -> "عادي"
                        },
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                // GPS My Location Button
                FilledTonalIconButton(
                    onClick = { captureCurrentGps() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "تحديد موقعي GPS", modifier = Modifier.size(18.dp))
                }

                // Filter Show All vs Selected
                TextButton(
                    onClick = { showAllDevices = !showAllDevices },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(if (showAllDevices) "المحدد فقط" else "كل الأجهزة", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Unconfigured notice if devices is empty
        // Compact Warning if MikroTik is not configured
        if (!isMikroTikConfigured && devices.isEmpty()) {
            Card(
                shape = RoundedCornerShape(10.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(15.dp))
                    Text(
                        text = "تكوين إعدادات راوتر MikroTik لظهور الأجهزة على الخريطة",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF92400E),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onNavigateSettings,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("الإعدادات", color = Color(0xFFD97706), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Quick Device Selector Strip
        if (devices.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                devices.forEach { device ->
                    val isSelected = focusedDevice?.id == device.id
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onSelectDevice(device)
                            inputLat = "%.6f".format(Locale.US, device.latitude)
                            inputLng = "%.6f".format(Locale.US, device.longitude)
                            scope.launch {
                                cameraPositionState.animate(
                                    CameraUpdateFactory.newLatLngZoom(
                                        LatLng(device.latitude, device.longitude),
                                        17f
                                    )
                                )
                            }
                        },
                        label = { Text(device.name, style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = {
                            val dotColor = if (device.status == DeviceStatus.ONLINE) Color(0xFF10B981) else Color(0xFFEF4444)
                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                        }
                    )
                }
            }
        }

        // The Google Map Card with Satellite View
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                properties = MapProperties(
                    mapType = currentMapType,
                    isBuildingEnabled = true,
                    isMyLocationEnabled = hasLocationPermission
                ),
                uiSettings = MapUiSettings(
                    zoomControlsEnabled = true,
                    compassEnabled = true,
                    myLocationButtonEnabled = hasLocationPermission
                ),
                onMapClick = { latLng ->
                    if (focusedDevice != null) {
                        onUpdateDeviceLocation(focusedDevice.id, latLng.latitude, latLng.longitude)
                        inputLat = "%.6f".format(Locale.US, latLng.latitude)
                        inputLng = "%.6f".format(Locale.US, latLng.longitude)
                        geoFeedbackMessage = "تم تثبيت موقع ${focusedDevice.name} على النقطة المحددة!"
                    }
                }
            ) {
                // Real Live Phone Location Marker
                if (phoneLocation != null) {
                    Marker(
                        state = rememberMarkerState(position = phoneLocation!!),
                        title = "موقعي الحالي (هذا الهاتف)",
                        snippet = "الإحداثيات الحقيقية لهاتفك المحمول",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET)
                    )
                }

                visibleDevices.forEach { device ->
                    val isSelected = focusedDevice?.id == device.id
                    val isOnline = device.status == DeviceStatus.ONLINE
                    val markerHue = if (isSelected) {
                        BitmapDescriptorFactory.HUE_AZURE
                    } else if (isOnline) {
                        BitmapDescriptorFactory.HUE_GREEN
                    } else {
                        BitmapDescriptorFactory.HUE_RED
                    }

                    Marker(
                        state = rememberMarkerState(
                            position = LatLng(device.latitude, device.longitude)
                        ),
                        title = device.name,
                        snippet = "${device.role} · ${device.ipAddress} · ${if (isOnline) "متصل" else "غير متصل"}",
                        icon = BitmapDescriptorFactory.defaultMarker(markerHue),
                        onClick = {
                            onSelectDevice(device)
                            inputLat = "%.6f".format(Locale.US, device.latitude)
                            inputLng = "%.6f".format(Locale.US, device.longitude)
                            false
                        }
                    )
                }
            }
        }

        // Bottom Coordinates Editor & Device Info Card - Ultra Compact
        if (focusedDevice != null) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier.size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Place,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(focusedDevice.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("(${focusedDevice.ipAddress})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        val statusColor = if (focusedDevice.status == DeviceStatus.ONLINE) Color(0xFF10B981) else Color(0xFFEF4444)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = statusColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = if (focusedDevice.status == DeviceStatus.ONLINE) "متصل" else "غير متصل",
                                color = statusColor,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = inputLat,
                            onValueChange = { inputLat = it },
                            placeholder = { Text("Lat", style = MaterialTheme.typography.labelSmall) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(8.dp)
                        )

                        OutlinedTextField(
                            value = inputLng,
                            onValueChange = { inputLng = it },
                            placeholder = { Text("Lng", style = MaterialTheme.typography.labelSmall) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(8.dp)
                        )

                        Button(
                            onClick = {
                                val lat = inputLat.toDoubleOrNull()
                                val lng = inputLng.toDoubleOrNull()
                                if (lat != null && lng != null) {
                                    onUpdateDeviceLocation(focusedDevice.id, lat, lng)
                                    geoFeedbackMessage = "تم حفظ إحداثيات ${focusedDevice.name} بنجاح!"
                                    scope.launch {
                                        cameraPositionState.animate(
                                            CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), 17f)
                                        )
                                    }
                                } else {
                                    geoFeedbackMessage = "يرجى إدخال أرقام إحداثيات صحيحة"
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("حفظ", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
