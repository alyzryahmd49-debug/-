package com.lanmanager.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap as GmsGoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.*
import com.lanmanager.data.LocalStorage
import com.lanmanager.model.DeviceStatus
import com.lanmanager.model.NetworkDevice
import com.lanmanager.ui.components.AppCard
import com.lanmanager.ui.components.CompactInputBox
import com.lanmanager.ui.components.CompactWarningBanner
import com.lanmanager.ui.components.FeedbackBanner
import com.lanmanager.ui.components.LiveConnectionBadge
import com.lanmanager.ui.theme.BrandTheme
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
    val sem = BrandTheme.colors
    LaunchedEffect(Unit) {
        runCatching {
            MapsInitializer.initialize(context.applicationContext)
        }.onFailure { e ->
            Log.e("MapScreen", "MapsInitializer failed", e)
        }
    }
    var showAllDevices by remember { mutableStateOf(true) }
    var currentMapType by remember {
        val saved = LocalStorage.getMapType(context)
        mutableStateOf(
            runCatching { MapType.valueOf(saved) }
                .getOrDefault(MapType.SATELLITE)
                .let { if (it == MapType.NONE) MapType.SATELLITE else it }
        )
    }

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
    var geoFeedbackTone by remember { mutableStateOf("info") }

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

            scope.launch {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), 18f)
                )
            }

            if (focusedDevice != null) {
                onUpdateDeviceLocation(focusedDevice.id, lat, lng)
            }
            distributeDevicesAroundCurrentGps(lat, lng)
            geoFeedbackTone = "success"
            geoFeedbackMessage = "تم تحديد موقع الهاتف وتوزيع أجهزة الشبكة في محيط موقعك الفعلي!"
        } else {
            geoFeedbackTone = "warning"
            geoFeedbackMessage = "تعذر الحصول على إشارة GPS، تأكد من تشغيل الموقع الجغرافي بالهاتف"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Feedback message banner
        AnimatedVisibility(visible = geoFeedbackMessage != null) {
            geoFeedbackMessage?.let { msg ->
                FeedbackBanner(
                    message = msg,
                    tone = geoFeedbackTone,
                    onDismiss = { geoFeedbackMessage = null }
                )
            }
        }

        // Compact Top Controls Bar
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "خريطة الأجهزة",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "${visibleDevices.size} من ${devices.size} جهاز معروض على الخريطة",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            val next = when (currentMapType) {
                                MapType.SATELLITE -> MapType.HYBRID
                                MapType.HYBRID -> MapType.TERRAIN
                                MapType.TERRAIN -> MapType.NORMAL
                                else -> MapType.SATELLITE
                            }
                            currentMapType = next
                            LocalStorage.saveMapType(context, next.name)
                        },
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = "نوع الخريطة", modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = when (currentMapType) {
                                MapType.SATELLITE -> "قمر"
                                MapType.HYBRID -> "هجين"
                                MapType.TERRAIN -> "تضاريس"
                                else -> "عادي"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalIconButton(
                        onClick = { captureCurrentGps() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = "تحديد موقعي GPS", modifier = Modifier.size(16.dp))
                    }

                    OutlinedButton(
                        onClick = { showAllDevices = !showAllDevices },
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            if (showAllDevices) "المحدد" else "الكل",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Theme-aware unconfigured warning if devices empty
        if (!isMikroTikConfigured && devices.isEmpty()) {
            CompactWarningBanner(
                message = "كوّن إعدادات MikroTik لظهور الأجهزة على الخريطة",
                actionLabel = "الإعدادات",
                onAction = onNavigateSettings
            )
        }

        // Slim Quick Device Selector Strip
        if (devices.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                devices.forEach { device ->
                    val isSelected = focusedDevice?.id == device.id
                    val dotColor = if (device.status == DeviceStatus.ONLINE) sem.success else sem.danger
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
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
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                device.name,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // The Google Map container (Box without Card clipping/alpha layer so SurfaceView always renders!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(1.dp)
        ) {
            val lockedMapProperties = remember(currentMapType, hasLocationPermission) {
                MapProperties(
                    mapType = currentMapType,
                    isBuildingEnabled = currentMapType == MapType.NORMAL,
                    isIndoorEnabled = false,
                    isMyLocationEnabled = hasLocationPermission
                )
            }
            val lockedMapUiSettings = remember(hasLocationPermission) {
                MapUiSettings(
                    zoomControlsEnabled = true,
                    compassEnabled = true,
                    myLocationButtonEnabled = hasLocationPermission
                )
            }
            val initialGmsMapType = remember {
                when (currentMapType) {
                    MapType.SATELLITE -> GmsGoogleMap.MAP_TYPE_SATELLITE
                    MapType.HYBRID -> GmsGoogleMap.MAP_TYPE_HYBRID
                    MapType.TERRAIN -> GmsGoogleMap.MAP_TYPE_TERRAIN
                    else -> GmsGoogleMap.MAP_TYPE_NORMAL
                }
            }

            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                properties = lockedMapProperties,
                uiSettings = lockedMapUiSettings,
                googleMapOptionsFactory = {
                    GoogleMapOptions().mapType(initialGmsMapType)
                },
                onMapLoaded = {
                    Log.d("MapScreen", "GoogleMap loaded successfully (mapType=$currentMapType)")
                },
                onMapClick = { latLng ->
                    if (focusedDevice != null) {
                        onUpdateDeviceLocation(focusedDevice.id, latLng.latitude, latLng.longitude)
                        inputLat = "%.6f".format(Locale.US, latLng.latitude)
                        inputLng = "%.6f".format(Locale.US, latLng.longitude)
                        geoFeedbackTone = "success"
                        geoFeedbackMessage = "تم تثبيت موقع ${focusedDevice.name} على النقطة المحددة!"
                    }
                }
            ) {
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

        // Bottom Coordinates Editor & Device Info Card - Compact & Non-clipping
        if (focusedDevice != null) {
            AppCard(
                cornerRadius = 16.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                focusedDevice.name,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                focusedDevice.ipAddress,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }

                        LiveConnectionBadge(
                            isOnline = focusedDevice.status == DeviceStatus.ONLINE,
                            onlineLabel = "متصل",
                            offlineLabel = "غير متصل"
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactInputBox(
                            value = inputLat,
                            onValueChange = { inputLat = it },
                            placeholder = "Lat",
                            monospace = true,
                            height = 38.dp,
                            modifier = Modifier.weight(1f)
                        )

                        CompactInputBox(
                            value = inputLng,
                            onValueChange = { inputLng = it },
                            placeholder = "Lng",
                            monospace = true,
                            height = 38.dp,
                            modifier = Modifier.weight(1f)
                        )

                        Button(
                            onClick = {
                                val lat = inputLat.toDoubleOrNull()
                                val lng = inputLng.toDoubleOrNull()
                                if (lat != null && lng != null) {
                                    onUpdateDeviceLocation(focusedDevice.id, lat, lng)
                                    geoFeedbackTone = "success"
                                    geoFeedbackMessage = "تم حفظ إحداثيات ${focusedDevice.name} بنجاح!"
                                    scope.launch {
                                        cameraPositionState.animate(
                                            CameraUpdateFactory.newLatLngZoom(LatLng(lat, lng), 17f)
                                        )
                                    }
                                } else {
                                    geoFeedbackTone = "error"
                                    geoFeedbackMessage = "يرجى إدخال أرقام إحداثيات صحيحة"
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Text("حفظ", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
