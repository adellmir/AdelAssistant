package com.adel.assistant.ui.screens

import com.adel.assistant.ui.components.AdelOutlinedTextField

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.adel.assistant.data.FileExport
import com.adel.assistant.data.FilePicker
import com.adel.assistant.data.ExportHub
import com.adel.assistant.data.CoordGoto
import com.adel.assistant.data.MapOverlayPoint
import com.adel.assistant.data.MapOverlayStore
import com.adel.assistant.data.ReportEntry
import com.adel.assistant.data.TunnelReportStore
import com.adel.assistant.data.TunnelMapBgStore
import com.adel.assistant.data.TunnelLayerPrefs
import com.adel.assistant.data.SurveyPoint
import com.adel.assistant.data.PointConverter
import com.adel.assistant.data.PointImport
import com.adel.assistant.data.TunnelBenchmarkPoint
import com.adel.assistant.data.TunnelBenchmarkStore
import com.adel.assistant.data.DxfModel
import com.adel.assistant.data.UtmGeo
import com.adel.assistant.data.LiveLocationStore
import com.adel.assistant.data.filterNumericInput
import com.adel.assistant.data.formatEn
import com.adel.assistant.data.toDoubleOrNullFa
import com.adel.assistant.ui.ScreenTopBar
import com.adel.assistant.ui.PendingTunnelLookup
import com.adel.assistant.navigation.Routes
import com.adel.assistant.data.PendingNavigate
import com.adel.assistant.ui.theme.Background
import com.adel.assistant.ui.theme.Surface as SurfaceColor
import com.adel.assistant.ui.theme.TextPrimary
import com.adel.assistant.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/**
 * نقشه تونل:
 * پس‌زمینه ثابت محور تونل + نقاط گزارش + نقاط دستی/GPS
 * پس‌زمینه ماهواره / شهری اختیاری
 */
@Composable
fun TunnelExcavationMapScreen(color: Color, onBack: () -> Unit, onNavigate: (String) -> Unit = {}) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val numKb = KeyboardOptions(keyboardType = KeyboardType.Number)

    var tunnelPts by remember { mutableStateOf(TunnelReportStore.allPoints(context)) }
    var bgModel by remember { mutableStateOf<DxfModel?>(TunnelMapBgStore.parseModel(context)) }
    var showBg by remember { mutableStateOf(TunnelLayerPrefs.showBg(context)) }
    var reportPts by remember { mutableStateOf(listOf<ReportEntry>()) }
    var overlays by remember { mutableStateOf(MapOverlayStore.all(context)) }

    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(Offset.Zero) }
    var needFit by remember { mutableStateOf(true) }

    var baseMap by remember {
        mutableStateOf(
            try { TunnelBaseMap.valueOf(TunnelLayerPrefs.baseMapName(context)) }
            catch (_: Exception) { TunnelBaseMap.NONE }
        )
    }
    var showBaseDialog by remember { mutableStateOf(false) }
    var tiles by remember { mutableStateOf<List<TunnelTileBmp>>(emptyList()) }
    var zone by remember { mutableStateOf(40) }

    var showTunnel by remember { mutableStateOf(TunnelLayerPrefs.showTunnel(context)) }
    var showReport by remember { mutableStateOf(TunnelLayerPrefs.showReport(context)) }
    var showOverlay by remember { mutableStateOf(TunnelLayerPrefs.showOverlay(context)) }
    var showManualList by remember { mutableStateOf(false) }
    var showEvents by remember { mutableStateOf(TunnelLayerPrefs.showEvents(context)) }
    var infoTunnelPt by remember { mutableStateOf<TunnelReportStore.TunnelPoint?>(null) }
    var crosshairMode by remember { mutableStateOf(false) }
    var showGotoDialog by remember { mutableStateOf(false) }
    var gotoLine by remember { mutableStateOf("") }
    var gotoZone by remember { mutableStateOf("40") }
    var gotoPointNo by remember { mutableStateOf("") }
    var gotoKm by remember { mutableStateOf("") }
    var gotoMarker by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var crosshairEditOverlayId by remember { mutableStateOf<String?>(null) }
    var crosshairDimId by remember { mutableStateOf<String?>(null) }
    var layerColors by remember { mutableStateOf(TunnelLayerPrefs.loadColors(context)) }
    var colorEditLayer by remember { mutableStateOf<String?>(null) }
    var showBenchmarkDialog by remember { mutableStateOf(false) }
    var showBenchmarks by remember { mutableStateOf(TunnelLayerPrefs.showBenchmarks(context)) }
    var dimMode by remember { mutableStateOf(false) }
    var dimA by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var dimB by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var dimMsg by remember { mutableStateOf<String?>(null) }
    var benchmarks by remember { mutableStateOf(TunnelBenchmarkStore.all(context)) }
    var menuOpen by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("نقشه تونل") }

    var selectedId by remember { mutableStateOf<String?>(null) }
    var editMode by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var draftX by remember { mutableStateOf("") }
    var draftY by remember { mutableStateOf("") }
    var draftZ by remember { mutableStateOf("") }
    var draftD by remember { mutableStateOf("") }
    var draftKm by remember { mutableStateOf("") }
    var draftId by remember { mutableStateOf<String?>(null) }

    var myLoc by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var hasGps by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    // هر بار ورود به صفحه، نقاط تازه‌ثبت‌شده از «نقاط تونل» بارگذاری شوند
    LaunchedEffect(Unit) {
        tunnelPts = TunnelReportStore.allPoints(context)
        reportPts = TunnelReportStore.allEntries(context).map { TunnelReportStore.ensureCoords(context, it) }
            .filter { it.x != 0.0 || it.y != 0.0 }
        overlays = MapOverlayStore.all(context)
        benchmarks = TunnelBenchmarkStore.all(context)
        showTunnel = true
        needFit = true
        status = "تونل ${tunnelPts.size} | گزارش ${reportPts.size} | دستی ${overlays.size}"
    }

    fun reload() {
        tunnelPts = TunnelReportStore.allPoints(context)
        reportPts = TunnelReportStore.allEntries(context).map { TunnelReportStore.ensureCoords(context, it) }
            .filter { it.x != 0.0 || it.y != 0.0 }
        overlays = MapOverlayStore.all(context)
        benchmarks = TunnelBenchmarkStore.all(context)
        bgModel = TunnelMapBgStore.parseModel(context)
        needFit = true
        status = "تونل ${tunnelPts.size} | گزارش ${reportPts.size} | دستی ${overlays.size}"
    }

    LaunchedEffect(Unit) { reload() }

    fun worldBounds(): Pair<Offset, Offset>? {
        val xs = mutableListOf<Double>()
        val ys = mutableListOf<Double>()
        tunnelPts.forEach { xs += it.x; ys += it.y }
        reportPts.forEach { xs += it.x; ys += it.y }
        overlays.forEach { xs += it.x; ys += it.y }
        bgModel?.lines?.forEach { ln ->
            xs += ln.x1; ys += ln.y1; xs += ln.x2; ys += ln.y2
        }
        if (xs.isEmpty()) return null
        return Offset(xs.min().toFloat(), ys.min().toFloat()) to
            Offset(xs.max().toFloat(), ys.max().toFloat())
    }

    fun fit() {
        val b = worldBounds() ?: return
        val (mn, mx) = b
        val w = (mx.x - mn.x).coerceAtLeast(1f)
        val h = (mx.y - mn.y).coerceAtLeast(1f)
        val cw = canvasSize.x.coerceAtLeast(1f)
        val ch = canvasSize.y.coerceAtLeast(1f)
        val sx = (cw * 0.88f) / w
        val sy = (ch * 0.88f) / h
        scale = min(sx, sy).coerceIn(0.000001f, 5000f)
        val cx = (mn.x + mx.x) / 2f
        val cy = (mn.y + mx.y) / 2f
        offset = Offset(cw / 2f - cx * scale, ch / 2f + cy * scale)
        needFit = false
    }

    fun worldToScreen(x: Double, y: Double): Offset =
        Offset((x * scale + offset.x).toFloat(), (-y * scale + offset.y).toFloat())

    fun screenToWorld(sx: Float, sy: Float): Pair<Double, Double> {
        val x = (sx - offset.x) / scale
        val y = -(sy - offset.y) / scale
        return x.toDouble() to y.toDouble()
    }

    LaunchedEffect(needFit, canvasSize, tunnelPts, reportPts, overlays) {
        if (needFit && canvasSize.x > 0f &&
            (tunnelPts.isNotEmpty() || reportPts.isNotEmpty() || overlays.isNotEmpty())
        ) {
            fit()
        }
    }

    // بارگذاری کاشی ماهواره/شهری
    LaunchedEffect(baseMap, scale, offset, canvasSize, zone) {
        if (baseMap == TunnelBaseMap.NONE || canvasSize.x <= 0f) {
            tiles = emptyList()
            return@LaunchedEffect
        }
        val (e0, n0) = screenToWorld(0f, canvasSize.y)
        val (e1, n1) = screenToWorld(canvasSize.x, 0f)
        val minE = min(e0, e1); val maxE = max(e0, e1)
        val minN = min(n0, n1); val maxN = max(n0, n1)
        val corners = listOf(
            UtmGeo.toLatLon(minE, minN, zone),
            UtmGeo.toLatLon(minE, maxN, zone),
            UtmGeo.toLatLon(maxE, minN, zone),
            UtmGeo.toLatLon(maxE, maxN, zone)
        )
        val minLat = corners.minOf { it.first }
        val maxLat = corners.maxOf { it.first }
        val minLon = corners.minOf { it.second }
        val maxLon = corners.maxOf { it.second }
        val z = estimateTunnelZoom(minLat, maxLat, minLon, maxLon, canvasSize.x)
        tiles = withContext(Dispatchers.IO) {
            loadTunnelTiles(minLat, maxLat, minLon, maxLon, z, baseMap)
        }
    }

    fun fillFromNearest(x: Double, y: Double) {
        val n = TunnelReportStore.findNearestByXy(context, x, y)
        if (n != null) {
            draftKm = formatEn("%.3f", n.km)
            val elev = n.elevDiff.toDoubleOrNullFa()
            draftZ = if (elev != null) formatEn("%.3f", elev) else "0"
        } else {
            draftKm = "0"; draftZ = "0"
        }
        draftX = formatEn("%.3f", x)
        draftY = formatEn("%.3f", y)
    }

    fun openAddAt(x: Double, y: Double, id: String? = null, d0: String = "") {
        draftId = id
        fillFromNearest(x, y)
        draftD = d0
        showAddDialog = true
    }

    fun centerWorldRaw(): Pair<Double, Double> {
        if (canvasSize.x <= 0f) return 0.0 to 0.0
        return screenToWorld(canvasSize.x / 2f, canvasSize.y / 2f)
    }

    fun centerWorldSnapped(): Pair<Double, Double> {
        val raw = centerWorldRaw()
        var best = raw
        var bestD = 0.01
        fun consider(x: Double, y: Double) {
            val d = kotlin.math.hypot(x - raw.first, y - raw.second)
            if (d <= bestD) { bestD = d; best = x to y }
        }
        tunnelPts.forEach { consider(it.x, it.y) }
        overlays.forEach { consider(it.x, it.y) }
        reportPts.forEach { consider(it.x, it.y) }
        return best
    }

    fun nearestOverlayId(wx: Double, wy: Double, tol: Double = 0.01): String? {
        var id: String? = null
        var best = tol
        overlays.forEach { o ->
            val d = kotlin.math.hypot(o.x - wx, o.y - wy)
            if (d <= best) { best = d; id = o.id }
        }
        return id
    }

    fun registerFromCrosshair() {
        val (x, y) = try {
            centerWorldSnapped()
        } catch (_: Exception) {
            centerWorldRaw()
        }
        val editId = crosshairEditOverlayId
        if (editId != null) {
            try {
                MapOverlayStore.delete(context, editId)
                overlays = MapOverlayStore.all(context)
            } catch (_: Exception) { }
            crosshairEditOverlayId = null
            crosshairDimId = null
            draftId = null
        }
        try {
            fillFromNearest(x, y)
        } catch (_: Exception) {
            draftKm = "0"; draftZ = "0"
        }
        draftX = formatEn("%.3f", x)
        draftY = formatEn("%.3f", y)
        if (draftD.isBlank()) draftD = ""
        showAddDialog = true
        status = "ثبت موقعیت مرکز تارگت"
    }

    fun copyReportText() {
        val x = draftX.toDoubleOrNullFa() ?: return
        val y = draftY.toDoubleOrNullFa() ?: return
        val z = draftZ
        val km = draftKm
        val text = buildString {
            append("موقعیت\n")
            append(formatEn("X = %.3f\n", x))
            append(formatEn("Y = %.3f\n", y))
            append("کیلومتر ")
            append(km)
            append("\nعمق ")
            append(z)
        }
        clipboard.setText(AnnotatedString(text))
        status = "متن گزارش در کلیپ‌بورد کپی شد"
    }

    fun saveDraftAsEvent() {
        val x = draftX.toDoubleOrNullFa() ?: return
        val y = draftY.toDoubleOrNullFa() ?: return
        val z = draftZ.toDoubleOrNullFa() ?: 0.0
        val km = draftKm.toDoubleOrNullFa() ?: 0.0
        val d = draftD.trim()
        if (d.isBlank()) {
            status = "مشخصات نقطه الزامی است"; return
        }
        val id = draftId ?: MapOverlayStore.nextId(context)
        MapOverlayStore.upsert(context, MapOverlayPoint(id, x, y, z, d, km, "manual"))
        overlays = MapOverlayStore.all(context)
        try {
            val nearest = TunnelReportStore.findNearestByXy(context, x, y)
            val baseNo = nearest?.pointNo?.substringBefore(".") ?: km.toString()
            val no = try {
                TunnelReportStore.nextSubPointNo(context, baseNo)
            } catch (_: Throwable) {
                formatEn("%.0f", km * 1000)
            }
            TunnelReportStore.savePoint(
                context,
                TunnelReportStore.TunnelPoint(no, x, y, z, km, draftZ, "", d)
            )
            tunnelPts = TunnelReportStore.allPoints(context)
        } catch (e: Exception) {
            status = "ذخیره جزئی: ${e.message}"
        }
        selectedId = id
        showAddDialog = false
        crosshairMode = false
        crosshairDimId = null
        status = "در اتفاقات تونل ثبت شد"
    }

    fun saveDraft() {
        val x = draftX.toDoubleOrNullFa() ?: return
        val y = draftY.toDoubleOrNullFa() ?: return
        val z = draftZ.toDoubleOrNullFa() ?: 0.0
        val km = draftKm.toDoubleOrNullFa() ?: 0.0
        val d = draftD.trim()
        if (d.isBlank()) {
            status = "فیلد D (توضیح/نوع) الزامی است"; return
        }
        val id = draftId ?: MapOverlayStore.nextId(context)
        MapOverlayStore.upsert(context, MapOverlayPoint(id, x, y, z, d, km, "manual"))
        overlays = MapOverlayStore.all(context)
        selectedId = id
        showAddDialog = false
        status = "نقطه $id ذخیره شد"
    }

    fun exportCsv() {
        val pts = overlays
        if (pts.isEmpty()) { status = "نقطهٔ دستی برای CSV نیست"; return }
        val ok = ExportHub.exportText(
            context, "tunnel_map_points.csv", MapOverlayStore.toCsvBody(pts), "text/csv"
        ) != null
        status = if (ok) "CSV ذخیره شد" else "خطا در CSV"
    }

    fun exportDxf() {
        val fromReport = reportPts.map {
            MapOverlayPoint(it.dateLabel, it.x, it.y, it.z, formatEn("%.3f", it.km), it.km, "report")
        }
        val all = overlays + fromReport
        if (all.isEmpty()) { status = "نقطه‌ای برای DXF نیست"; return }
        val ok = ExportHub.exportText(
            context, "tunnel_map.dxf", MapOverlayStore.toDxf(all), "application/dxf"
        ) != null
        status = if (ok) "DXF ذخیره شد" else "خطا در DXF"
    }

    fun readGps(registerPoint: Boolean = false) {
        try {
            LiveLocationStore.ensure(context)
            val fix = LiveLocationStore.currentOrNull()
            val locBest: Location? = if (fix != null) {
                Location("live").apply {
                    latitude = fix.lat
                    longitude = fix.lon
                    if (fix.accuracy > 0) accuracy = fix.accuracy
                }
            } else {
                val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
                var best: Location? = null
                for (pr in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                    if (!lm.isProviderEnabled(pr)) continue
                    @Suppress("MissingPermission")
                    val loc = lm.getLastKnownLocation(pr) ?: continue
                    val cur = best
                    if (cur == null || loc.accuracy < cur.accuracy) best = loc
                }
                best
            }
            if (locBest == null) { status = "موقعیت GPS در دسترس نیست"; return }
            val zUse = if (LiveLocationStore.hasFix) LiveLocationStore.zone else zone
            val (e, n) = UtmGeo.fromLatLon(locBest.latitude, locBest.longitude, zUse)
            myLoc = e to n
            needFit = false
            // مرکز نقشه را نزدیک موقعیت نبریم مگر کاربر بخواهد — فقط نشان بده
            if (registerPoint) {
                openAddAt(e, n, d0 = "GPS")
                status = "GPS ثبت نقطه — توضیح (D) را وارد کن"
            } else {
                status = String.format(java.util.Locale.US, "موقعیت شما: E=%.2f N=%.2f", e, n)
            }
        } catch (_: SecurityException) {
            status = "مجوز موقعیت لازم است"
        } catch (e: Exception) {
            status = "خطا GPS: ${e.message}"
        }
    }

    // موقعیت سراسری — هر ۵ ثانیه مارکر من به‌روز شود
    LaunchedEffect(hasGps) {
        if (!hasGps) return@LaunchedEffect
        LiveLocationStore.ensure(context)
        while (true) {
            val f = LiveLocationStore.currentOrNull()
            if (f != null) {
                myLoc = f.easting to f.northing
            } else {
                LiveLocationStore.readBestOnce(context)?.let {
                    myLoc = LiveLocationStore.easting to LiveLocationStore.northing
                }
            }
            kotlinx.coroutines.delay(5_000)
        }
    }

        val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasGps = granted
        if (granted) readGps(registerPoint = false) else status = "مجوز موقعیت رد شد"
    }

    val mapUploadLauncher = rememberLauncherForActivityResult(
        FilePicker.contract()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@rememberLauncherForActivityResult
            TunnelMapBgStore.saveBytes(context, bytes)
            bgModel = TunnelMapBgStore.parseModel(context)
            needFit = true
            status = if (bgModel == null || bgModel!!.isEmpty) "فایل ذخیره شد ولی خط ترسیمی پیدا نشد"
            else "نقشه تونل بارگذاری شد (${bgModel!!.lines.size} خط) — در پشتیبان ZIP می‌آید"
        } catch (e: Exception) {
            status = "خطا در بارگذاری نقشه: ${e.message}"
        }
    }

    Column(Modifier.fillMaxSize().background(Background)) {
        ScreenTopBar(title = "نقشه تونل", color = color, onBack = onBack)

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(8.dp)
                .background(
                    when (baseMap) {
                        TunnelBaseMap.SATELLITE -> Color(0xFF111111)
                        TunnelBaseMap.STREET -> Color(0xFF202124)
                        else -> Color(0xFF1A1C1E)
                    },
                    RoundedCornerShape(12.dp)
                )
        ) {
            // منوی شیشه‌ای کرکره‌ای — گوشه بالا راست
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .zIndex(10f)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0x66FFFFFF),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    modifier = Modifier.size(40.dp)
                ) {
                    IconButton(onClick = { menuOpen = !menuOpen }, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            if (menuOpen) Icons.Outlined.Close else Icons.Outlined.Menu,
                            if (menuOpen) "بستن منو" else "منو",
                            tint = Color.White
                        )
                    }
                }
                
            AnimatedVisibility(
                    visible = menuOpen,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xAA1B1B1B),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .width(56.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            IconButton(onClick = { reload() }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.Refresh, "تازه‌سازی", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            IconButton(onClick = { needFit = true; fit() }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.ZoomOutMap, "فیت", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            // فقط نمایش موقعیت روی نقشه (ثبت نقطه نیست)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = {
                                        if (!hasGps) permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                        else readGps(registerPoint = false)
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.MyLocation,
                                        "موقعیت من",
                                        tint = if (myLoc != null) Color(0xFF42A5F5) else Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Text("موقعیت", color = Color(0xFF90CAF9), fontSize = 9.sp)
                            }
                            // ثبت نقطه دستی روی مرکز صفحه
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = {
                                        val next = !crosshairMode
                                        crosshairMode = next
                                        crosshairEditOverlayId = null
                                        crosshairDimId = null
                                        menuOpen = false
                                        dimMode = false
                                        status = if (next)
                                            "تارگت فعال — نقشه را جابجا کنید، مرکز را تنظیم و ثبت بزنید"
                                        else
                                            "تارگت خاموش"
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Outlined.Add, "نقطه", tint = if (crosshairMode) color else Color.White, modifier = Modifier.size(22.dp))
                                }
                                Text("نقطه", color = if (crosshairMode) color else Color.White, fontSize = 9.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = { showManualList = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Outlined.List, "نقاط دستی", tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                                Text("دستی", color = Color.White, fontSize = 9.sp)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = {
                                        showGotoDialog = true
                                        menuOpen = false
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Outlined.Search, "برو به", tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                                Text("برو به", color = Color.White, fontSize = 9.sp)
                            }
                            IconButton(onClick = { editMode = !editMode }, modifier = Modifier.size(40.dp)) {
                                Icon(if (editMode) Icons.Outlined.Close else Icons.Outlined.Edit, null, tint = if (editMode) color else Color.White, modifier = Modifier.size(22.dp))
                            }
                            IconButton(onClick = { showBaseDialog = true }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.Map, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            IconButton(onClick = {
                                mapUploadLauncher.launch(arrayOf("*/*", "application/dxf", "text/*", "application/octet-stream"))
                            }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.Upload, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            // ورود بنچ‌مارک — مشخص و متمایز
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = { showBenchmarkDialog = true; menuOpen = false },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.FileOpen,
                                        "ورود نقاط",
                                        tint = Color(0xFF81C995),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Text("ورود", color = Color(0xFF81C995), fontSize = 9.sp)
                            }
                            // اندازه‌گذاری
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = {
                                        dimMode = !dimMode
                                        dimA = null; dimB = null; dimMsg = null
                                        if (dimMode) {
                                            crosshairMode = false
                                            crosshairEditOverlayId = null
                                            crosshairDimId = null
                                            status = "اندازه‌گذاری: مرکز تارگت را روی نقطه ۱ بگذارید و ثبت بزنید"
                                        } else {
                                            status = ""
                                        }
                                        menuOpen = false
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Straighten,
                                        "اندازه",
                                        tint = if (dimMode) color else Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Text("اندازه", color = if (dimMode) color else Color.White, fontSize = 9.sp)
                            }
                            IconButton(onClick = { showLayers = true }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.Layers, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            IconButton(onClick = { showExport = true }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.FileDownload, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }

            dimMsg?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = color,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp)
                ) {
                    Text(msg, color = Color.White, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(0.01f, 5000f)
                            offset = Offset(
                                offset.x + pan.x + (canvasSize.x / 2f - offset.x) * (1f - newScale / scale),
                                offset.y + pan.y + (canvasSize.y / 2f - offset.y) * (1f - newScale / scale)
                            )
                            scale = newScale
                        }
                    }
                    .pointerInput(editMode, overlays, scale, offset, dimMode) {
                        detectTapGestures { pos ->
                            if (dimMode || crosshairMode) {
                                // با تارگت — لمس نقشه برای انتخاب نقطه نادیده
                                return@detectTapGestures
                            }
                            var best: MapOverlayPoint? = null
                            var bestD = 40f
                            overlays.forEach { p ->
                                val s = worldToScreen(p.x, p.y)
                                val d = hypot(s.x - pos.x, s.y - pos.y)
                                if (d < bestD) { bestD = d; best = p }
                            }
                            if (best != null) {
                                selectedId = best!!.id
                                if (editMode) {
                                    openAddAt(best!!.x, best!!.y, best!!.id, best!!.d)
                                    draftZ = formatEn("%.3f", best!!.z)
                                    draftKm = formatEn("%.3f", best!!.km)
                                }
                            } else {
                                val (wx, wy) = screenToWorld(pos.x, pos.y)
                                val near = TunnelReportStore.findNearestByXy(context, wx, wy)
                                if (near != null) {
                                    val dist = kotlin.math.hypot(near.x - wx, near.y - wy)
                                    if (dist <= 0.50) {
                                        infoTunnelPt = near
                                        return@detectTapGestures
                                    }
                                }
                                if (editMode) {
                                    openAddAt(wx, wy)
                                }
                            }
                        }
                    }
                    .pointerInput(editMode, selectedId, scale) {
                        if (!editMode || selectedId == null) return@pointerInput
                        detectDragGestures { change, drag ->
                            change.consume()
                            val id = selectedId ?: return@detectDragGestures
                            val cur = overlays.firstOrNull { it.id == id } ?: return@detectDragGestures
                            val scr = worldToScreen(cur.x, cur.y)
                            val (wx, wy) = screenToWorld(scr.x + drag.x, scr.y + drag.y)
                            val n = TunnelReportStore.findNearestByXy(context, wx, wy)
                            val km = n?.km ?: cur.km
                            val z = n?.elevDiff?.toDoubleOrNullFa() ?: cur.z
                            MapOverlayStore.upsert(context, cur.copy(x = wx, y = wy, km = km, z = z))
                            overlays = MapOverlayStore.all(context)
                        }
                    }
            ) {
                canvasSize = Offset(size.width, size.height)

                // کاشی‌های پس‌زمینه
                if (baseMap != TunnelBaseMap.NONE) {
                    tiles.forEach { tile ->
                        val (eNW, nNW) = UtmGeo.fromLatLon(tile.latNorth, tile.lonWest, zone)
                        val (eNE, nNE) = UtmGeo.fromLatLon(tile.latNorth, tile.lonEast, zone)
                        val (eSW, nSW) = UtmGeo.fromLatLon(tile.latSouth, tile.lonWest, zone)
                        val (eSE, nSE) = UtmGeo.fromLatLon(tile.latSouth, tile.lonEast, zone)
                        val cNW = worldToScreen(eNW, nNW)
                        val cNE = worldToScreen(eNE, nNE)
                        val cSW = worldToScreen(eSW, nSW)
                        val cSE = worldToScreen(eSE, nSE)
                        val left = minOf(cNW.x, cNE.x, cSW.x, cSE.x)
                        val right = maxOf(cNW.x, cNE.x, cSW.x, cSE.x)
                        val top = minOf(cNW.y, cNE.y, cSW.y, cSE.y)
                        val bottom = maxOf(cNW.y, cNE.y, cSW.y, cSE.y)
                        val dstLeft = kotlin.math.floor(left.toDouble()).toInt() - 1
                        val dstTop = kotlin.math.floor(top.toDouble()).toInt() - 1
                        val dstRight = kotlin.math.ceil(right.toDouble()).toInt() + 1
                        val dstBottom = kotlin.math.ceil(bottom.toDouble()).toInt() + 1
                        val w = (dstRight - dstLeft).coerceAtLeast(2)
                        val h = (dstBottom - dstTop).coerceAtLeast(2)
                        drawImage(
                            image = tile.image,
                            dstOffset = IntOffset(dstLeft, dstTop),
                            dstSize = IntSize(w, h),
                            filterQuality = FilterQuality.Low
                        )
                    }
                }

                // نقشه ثابت آپلود‌شده (DXF) — خط + دایره + متن
                if (showBg) {
                    bgModel?.lines?.forEach { ln ->
                        val argb = layerColors[ln.layer]
                            ?: layerColors[ln.layer.lowercase()]
                            ?: 0xFF90CAF9.toInt()
                        drawLine(
                            Color(argb).copy(alpha = 0.9f),
                            worldToScreen(ln.x1, ln.y1),
                            worldToScreen(ln.x2, ln.y2),
                            strokeWidth = 2f
                        )
                    }
                    bgModel?.circles?.forEach { c ->
                        val center = worldToScreen(c.x, c.y)
                        val r = (c.r * scale).toFloat().coerceAtLeast(2f)
                        drawCircle(Color(0xFF90CAF9).copy(alpha = 0.7f), radius = r, center = center, style = Stroke(width = 2f))
                    }
                    bgModel?.texts?.forEach { tx ->
                        val pos = worldToScreen(tx.x, tx.y)
                        // ارتفاع متن DXF به پیکسل صفحه؛ حداقل خوانا
                        val hPx = (tx.height * scale).toFloat().coerceIn(14f, 48f)
                        val tp = Paint().apply {
                            this.color = android.graphics.Color.rgb(0xE3, 0xF2, 0xFD)
                            textSize = hPx
                            isAntiAlias = true
                            textAlign = Paint.Align.LEFT
                        }
                        drawContext.canvas.nativeCanvas.drawText(tx.text, pos.x, pos.y, tp)
                    }
                }

                if (showTunnel && tunnelPts.size >= 2) {
                    val sorted = tunnelPts.sortedBy { it.km }
                    for (i in 0 until sorted.lastIndex) {
                        val a = sorted[i]; val b = sorted[i + 1]
                        drawLine(
                            Color(0xFF8AB4F8),
                            worldToScreen(a.x, a.y),
                            worldToScreen(b.x, b.y),
                            strokeWidth = 3f
                        )
                    }
                }
                if (showTunnel) {
                    tunnelPts.forEach { p ->
                        drawCircle(Color(0xFF5F6368), radius = 4f, center = worldToScreen(p.x, p.y))
                    }
                }

                if (showReport) {
                    // ۷ سانتی‌متر در مختصات نقشه؛ حداقل خوانا روی صفحه
                    val textPx = (0.07f * scale).coerceIn(18f, 56f)
                    val textPaint = Paint().apply {
                        this.color = android.graphics.Color.rgb(0xE5, 0x39, 0x35) // قرمز
                        textSize = textPx
                        isAntiAlias = true
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.LEFT
                    }
                    reportPts.forEach { p ->
                        val c = worldToScreen(p.x, p.y)
                        val arm = max(8f, textPx * 0.35f)
                        val col = Color(0xFFE53935)
                        // ضربدر
                        drawLine(col, Offset(c.x - arm, c.y - arm), Offset(c.x + arm, c.y + arm), strokeWidth = 2.5f)
                        drawLine(col, Offset(c.x - arm, c.y + arm), Offset(c.x + arm, c.y - arm), strokeWidth = 2.5f)
                        // سه ردیف سمت راست نقطه: شماره / ارتفاع / کیلومتراژ
                        val lineH = textPx * 1.15f
                        val tx = c.x + arm + 6f
                        val ty = c.y
                        drawContext.canvas.nativeCanvas.apply {
                            drawText(p.dateLabel, tx, ty - lineH, textPaint)
                            drawText(formatEn("%.3f", p.z), tx, ty, textPaint)
                            drawText(formatEn("%.3f", p.km), tx, ty + lineH, textPaint)
                        }
                    }
                }

                // موقعیت فعلی کاربر
                myLoc?.let { (ex, ny) ->
                    val c = worldToScreen(ex, ny)
                    drawCircle(Color(0xFF2196F3).copy(alpha = 0.25f), radius = 22f, center = c)
                    drawCircle(Color(0xFF2196F3), radius = 10f, center = c)
                    drawCircle(Color.White, radius = 4f, center = c)
                }

                if (showOverlay) {
                    overlays.forEach { p ->
                        val c = worldToScreen(p.x, p.y)
                        val base = if (p.id == selectedId) color else Color(0xFFFFB74D)
                        val col = if (p.id == crosshairDimId) base.copy(alpha = 0.3f) else base
                        drawCircle(col, radius = 10f, center = c)
                        drawCircle(Color.White.copy(alpha = if (p.id == crosshairDimId) 0.3f else 1f), radius = 4f, center = c)
                        if (p.id == selectedId) {
                            drawCircle(col.copy(alpha = 0.35f), radius = 18f, center = c, style = Stroke(width = 2f))
                        }
                    }
                }
                // لایه «اتفاقات تونل»: نقاط کددار/توضیح‌دار + دستی + گزارش
                if (showEvents) {
                    val hPx = (0.20f * scale).coerceIn(14f, 72f)
                    val eventPaint = Paint().apply {
                        this.color = android.graphics.Color.rgb(0x43, 0xA0, 0x47)
                        textSize = hPx
                        isAntiAlias = true
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.RIGHT
                    }
                    // نقاط تونل که فیلد type (کد/توضیح) دارند
                    val codedPx = (0.07f * scale).coerceIn(18f, 56f)
                    val codedPaint = Paint().apply {
                        this.color = android.graphics.Color.rgb(0xAB, 0x47, 0xBC)
                        textSize = codedPx
                        isAntiAlias = true
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.RIGHT
                    }
                    tunnelPts.filter { it.type.isNotBlank() }.forEach { p ->
                        val c = worldToScreen(p.x, p.y)
                        drawCircle(Color(0xFFAB47BC), radius = 6f, center = c)
                        val tx = c.x - 10f
                        val ty = c.y + codedPx * 0.35f
                        drawContext.canvas.nativeCanvas.drawText(p.type.trim(), tx, ty, codedPaint)
                    }
                    overlays.filter { it.d.isNotBlank() }.forEach { p ->
                        val alpha = if (p.id == crosshairDimId) 0.35f else 1f
                        val c = worldToScreen(p.x, p.y)
                        drawCircle(Color(0xFFAB47BC).copy(alpha = alpha), radius = 6f, center = c)
                        val tx = c.x - 10f
                        val ty = c.y + codedPx * 0.35f
                        codedPaint.alpha = (255 * alpha).toInt()
                        drawContext.canvas.nativeCanvas.drawText(p.d.trim(), tx, ty, codedPaint)
                        codedPaint.alpha = 255
                    }
                    // گزارش روزانه: ریزش / انحراف اگر متن داشته باشند
                    reportPts.forEach { p ->
                        val note = listOf(p.collapse, p.deviation)
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .joinToString(" | ")
                        if (note.isBlank()) return@forEach
                        val c = worldToScreen(p.x, p.y)
                        drawCircle(Color(0xFF66BB6A), radius = 5f, center = c)
                        val tx = c.x - 10f
                        val ty = c.y + hPx * 0.35f
                        drawContext.canvas.nativeCanvas.drawText(note, tx, ty, eventPaint)
                    }
                }

                // بنچ‌مارک: متن سبز ۲۰؟ ۱۰ سانتی‌متر سمت راست — ردیف۱ نام، ردیف۲ تراز
                // خط اندازه‌گذاری + متن فاصله روی خط
                dimA?.let { a ->
                    val sa = worldToScreen(a.first, a.second)
                    drawCircle(Color(0xFFFFEB3B), radius = 8f, center = sa)
                    drawCircle(Color.Black.copy(alpha = 0.5f), radius = 10f, center = sa, style = Stroke(1.5f))
                    dimB?.let { b ->
                        val sb = worldToScreen(b.first, b.second)
                        drawLine(Color(0xFFFFEB3B), sa, sb, strokeWidth = 3.5f)
                        drawCircle(Color(0xFFFFEB3B), radius = 8f, center = sb)
                        drawCircle(Color.Black.copy(alpha = 0.5f), radius = 10f, center = sb, style = Stroke(1.5f))
                        val dist = kotlin.math.hypot(b.first - a.first, b.second - a.second)
                        val mid = Offset((sa.x + sb.x) / 2f, (sa.y + sb.y) / 2f)
                        val label = String.format(java.util.Locale.US, "%.3f m", dist)
                        val tp = Paint().apply {
                            this.color = android.graphics.Color.rgb(0xFF, 0xEB, 0x3B)
                            textSize = 36f
                            isAntiAlias = true
                            typeface = Typeface.DEFAULT_BOLD
                            textAlign = Paint.Align.CENTER
                            setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK)
                        }
                        drawContext.canvas.nativeCanvas.drawText(label, mid.x, mid.y - 8f, tp)
                    }
                }

                if (showBenchmarks) {
                    val hPx = (0.10f * scale).coerceIn(12f, 64f)
                    val bmPaint = Paint().apply {
                        this.color = android.graphics.Color.rgb(0x43, 0xA0, 0x47)
                        textSize = hPx
                        isAntiAlias = true
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.LEFT
                    }
                    benchmarks.forEach { bp ->
                        val c = worldToScreen(bp.x, bp.y)
                        drawCircle(Color(0xFF43A047), radius = 7f, center = c)
                        drawCircle(Color.White, radius = 3f, center = c)
                        val tx = c.x + 10f
                        val ty = c.y
                        val elev = String.format(java.util.Locale.US, "%.3f", bp.z)
                        drawContext.canvas.nativeCanvas.apply {
                            drawText(bp.name.ifBlank { bp.id }, tx, ty - hPx * 0.2f, bmPaint)
                            drawText(elev, tx, ty + hPx * 1.0f, bmPaint)
                        }
                    }
                }
                // مارکر برو به
                gotoMarker?.let { (ex, ny) ->
                    val s = worldToScreen(ex, ny)
                    drawCircle(Color(0xFFE53935), 16f, s)
                    drawCircle(Color.White, 7f, s)
                    drawCircle(Color(0xFFE53935), 3.5f, s)
                    drawLine(Color(0xFFE53935), Offset(s.x, s.y - 28f), Offset(s.x, s.y - 12f), 3f)
                }
            }
            // —— تارگت مرکزی + نوار ثبت (نقطه یا اندازه‌گذاری) ——
            if (crosshairMode || dimMode) {
                val cw = centerWorldSnapped()
                val editHintId = nearestOverlayId(cw.first, cw.second, 0.01) ?: crosshairEditOverlayId
                val inv = if (dimMode) Color(0xFFFFEB3B) else Color.White
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .zIndex(20f)
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val arm = 54f
                    val gap = 10f
                    val stroke = 3f
                    drawLine(inv, Offset(cx - arm, cy), Offset(cx - gap, cy), stroke)
                    drawLine(inv, Offset(cx + gap, cy), Offset(cx + arm, cy), stroke)
                    drawLine(inv, Offset(cx, cy - arm), Offset(cx, cy - gap), stroke)
                    drawLine(inv, Offset(cx, cy + gap), Offset(cx, cy + arm), stroke)
                    drawCircle(inv, radius = 6f, center = Offset(cx, cy), style = Stroke(2.5f))
                    drawCircle(Color.Black.copy(alpha = 0.35f), radius = 8f, center = Offset(cx, cy), style = Stroke(1.5f))
                }
                Surface(
                    color = Color(0xEE111111),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .zIndex(21f)
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp, start = 8.dp, end = 8.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (dimMode) {
                            TextButton(
                                onClick = {
                                    val pt = centerWorldSnapped()
                                    when {
                                        dimA == null -> {
                                            dimA = pt
                                            dimB = null
                                            dimMsg = "نقطه ۲: تارگت را بگذارید و ثبت بزنید"
                                            status = dimMsg ?: ""
                                        }
                                        dimB == null -> {
                                            dimB = pt
                                            val a = dimA!!
                                            val dist = kotlin.math.hypot(pt.first - a.first, pt.second - a.second)
                                            dimMsg = String.format(java.util.Locale.US, "طول = %.3f m", dist)
                                            status = dimMsg ?: ""
                                        }
                                        else -> {
                                            // اندازه‌گیری جدید از نقطه ۱
                                            dimA = pt
                                            dimB = null
                                            dimMsg = "نقطه ۲: تارگت را بگذارید و ثبت بزنید"
                                            status = dimMsg ?: ""
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) { Text("ثبت", color = Color(0xFFFFEB3B), fontSize = 14.sp) }
                            TextButton(
                                onClick = {
                                    dimMode = false
                                    dimA = null
                                    dimB = null
                                    dimMsg = null
                                    status = ""
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) { Text("برگشت", color = Color.White, fontSize = 14.sp) }
                        } else {
                            TextButton(
                                onClick = { registerFromCrosshair() },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) { Text("ثبت", color = color, fontSize = 14.sp) }
                            TextButton(
                                onClick = {
                                    if (editHintId != null) {
                                        crosshairEditOverlayId = editHintId
                                        crosshairDimId = editHintId
                                        status = "ویرایش — موقعیت جدید را بگذارید و ثبت کنید"
                                    } else {
                                        crosshairMode = false
                                        crosshairDimId = null
                                        crosshairEditOverlayId = null
                                        status = "تارگت خاموش"
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(if (editHintId != null) "ویرایش" else "برگشت", color = Color.White, fontSize = 14.sp)
                            }
                        }
                        Column {
                            Text(formatEn("E %.3f", cw.first), color = Color.White, fontSize = 12.sp)
                            Text(formatEn("N %.3f", cw.second), color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }


    }

    
    if (showManualList) {
        AlertDialog(
            onDismissRequest = { showManualList = false },
            title = { Text("نقاط دستی / GPS") },
            text = {
                if (overlays.isEmpty()) {
                    Text("نقطه دستی ثبت نشده", color = TextSecondary)
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(overlays, key = { it.id }) { p ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (p.id == selectedId) color.copy(alpha = 0.2f) else SurfaceColor,
                                onClick = { selectedId = p.id },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${p.id} — ${p.d}", color = TextPrimary, fontSize = 13.sp)
                                        Text(
                                            formatEn("X=%.2f Y=%.2f Z=%.2f KM=%.3f", p.x, p.y, p.z, p.km),
                                            color = TextSecondary, fontSize = 11.sp
                                        )
                                    }
                                    IconButton(onClick = {
                                        openAddAt(p.x, p.y, p.id, p.d)
                                        draftZ = formatEn("%.3f", p.z)
                                        draftKm = formatEn("%.3f", p.km)
                                        showManualList = false
                                    }) { Icon(Icons.Outlined.Edit, null, tint = color) }
                                    IconButton(onClick = {
                                        MapOverlayStore.delete(context, p.id)
                                        overlays = MapOverlayStore.all(context)
                                        if (selectedId == p.id) selectedId = null
                                    }) { Icon(Icons.Outlined.Delete, null, tint = Color(0xFFCF6679)) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showManualList = false }) { Text("بستن") } }
        )
    }

    if (showBaseDialog) {
        AlertDialog(
            onDismissRequest = { showBaseDialog = false },
            title = { Text("پس‌زمینه نقشه") },
            text = {
                Column {
                    TunnelBaseMap.values().forEach { item ->
                        TextButton(onClick = {
                            baseMap = item
                            TunnelLayerPrefs.setBaseMapName(context, item.name)
                            showBaseDialog = false
                        }) { Text(item.title) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBaseDialog = false }) { Text("بستن") }
            }
        )
    }

    if (showLayers) {
        val bgLayerNames = remember(bgModel) {
            bgModel?.lines?.map { it.layer.ifBlank { "0" } }?.distinct()?.sorted() ?: emptyList()
        }
        AlertDialog(
            onDismissRequest = { showLayers = false },
            title = { Text("لایه‌ها") },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(showBg, { showBg = it; TunnelLayerPrefs.setShowBg(context, it) }); Text("نقشه آپلود‌شده (DXF)")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(showTunnel, { showTunnel = it; TunnelLayerPrefs.setShowTunnel(context, it) }); Text("محور و نقاط تونل (ثابت)")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(showReport, { showReport = it; TunnelLayerPrefs.setShowReport(context, it) }); Text("نقاط حفاری گزارش")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(showOverlay, { showOverlay = it; TunnelLayerPrefs.setShowOverlay(context, it) }); Text("نقاط دستی / GPS")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = showEvents,
                            onCheckedChange = {
                                showEvents = it
                                TunnelLayerPrefs.setShowEvents(context, it)
                            }
                        )
                        Text("اتفاقات تونل")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(showBenchmarks, { showBenchmarks = it; TunnelLayerPrefs.setShowBenchmarks(context, it) })
                        Text("بنچ‌مارک")
                    }
                    if (bgLayerNames.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("رنگ لایه‌های خطی نقشه زمینه", color = TextSecondary, fontSize = 12.sp)
                        bgLayerNames.forEach { ly ->
                            val cur = layerColors[ly] ?: 0xFF90CAF9.toInt()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                Text(ly, modifier = Modifier.weight(1f), fontSize = 12.sp, color = TextPrimary)
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .background(Color(cur), RoundedCornerShape(4.dp))
                                        .clickable { colorEditLayer = ly }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLayers = false }) { Text("باشه") } }
        )
    }

    // انتخاب رنگ لایه خطی — ذخیره پایدار

    if (showBenchmarkDialog) {
        TunnelBenchmarkImportDialog(
            color = color,
            context = context,
            onDismiss = {
                showBenchmarkDialog = false
                benchmarks = TunnelBenchmarkStore.all(context)
            },
            onSaved = {
                benchmarks = TunnelBenchmarkStore.all(context)
                needFit = true
                status = "بنچ‌مارک: ${benchmarks.size} نقطه"
            }
        )
    }

    colorEditLayer?.let { ly ->
        AlertDialog(
            onDismissRequest = { colorEditLayer = null },
            title = { Text("رنگ لایه: $ly") },
            text = {
                Column {
                    TunnelLayerPrefs.palette.chunked(5).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            row.forEach { (name, argb) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier
                                            .size(36.dp)
                                            .background(Color(argb), RoundedCornerShape(4.dp))
                                            .clickable {
                                                layerColors = layerColors + (ly to argb)
                                                TunnelLayerPrefs.setColor(context, ly, argb)
                                                colorEditLayer = null
                                            }
                                    )
                                    Text(name, fontSize = 9.sp, color = TextSecondary)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { colorEditLayer = null }) { Text("بستن") }
            }
        )
    }

    if (showExport) {
        AlertDialog(
            onDismissRequest = { showExport = false },
            title = { Text("خروجی") },
            text = {
                Column {
                    Text("CSV: نقاط دستی X,Y,Z,D,KM", color = TextSecondary, fontSize = 12.sp)
                    Text("DXF: دستی + گزارش (ضربدر و سه متن)", color = TextSecondary, fontSize = 12.sp)
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { exportCsv(); showExport = false }) { Text("CSV") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { exportDxf(); showExport = false }) { Text("DXF") }
                }
            },
            dismissButton = { TextButton(onClick = { showExport = false }) { Text("بستن") } }
        )
    }

    if (showAddDialog) {
        val x0 = draftX.toDoubleOrNullFa() ?: 0.0
        val y0 = draftY.toDoubleOrNullFa() ?: 0.0
        val km0 = draftKm.toDoubleOrNullFa() ?: 0.0
        val ctxInfo = remember(km0) { TunnelReportStore.kmContext(context, km0) }
        val nearestEv = tunnelPts.filter { it.type.isNotBlank() }
            .minByOrNull { kotlin.math.hypot(it.x - x0, it.y - y0) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(if (crosshairDimId != null) "ویرایش اتفاق" else "ثبت نقطه / اتفاق") },
            text = {
                Column(
                    Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AdelOutlinedTextField(draftX, { draftX = filterNumericInput(it) }, label = { Text("X") }, keyboardOptions = numKb, singleLine = true, modifier = Modifier.weight(1f))
                        AdelOutlinedTextField(draftY, { draftY = filterNumericInput(it) }, label = { Text("Y") }, keyboardOptions = numKb, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AdelOutlinedTextField(draftZ, { draftZ = filterNumericInput(it) }, label = { Text("اختلاف تراز") }, keyboardOptions = numKb, singleLine = true, modifier = Modifier.weight(1f))
                        AdelOutlinedTextField(draftKm, { draftKm = filterNumericInput(it) }, label = { Text("کیلومتراژ") }, keyboardOptions = numKb, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    AdelOutlinedTextField(draftD, { draftD = it }, label = { Text("مشخصات نقطه (دستی)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = {
                        val x = draftX.toDoubleOrNullFa() ?: return@TextButton
                        val y = draftY.toDoubleOrNullFa() ?: return@TextButton
                        fillFromNearest(x, y)
                    }) { Text("پر کردن از نزدیک‌ترین نقطه تونل") }
                    val prevS = ctxInfo.prevShaft
                    val nextS = ctxInfo.nextShaft
                    val face = ctxInfo.prevReport ?: ctxInfo.nextReport
                    Text(
                        buildString {
                            append("شفت قبل: ")
                            append(prevS?.let { "${it.pointNo} (${formatEn("%.1f", it.distanceM)} m)" } ?: "—")
                            append("\nشفت بعد: ")
                            append(nextS?.let { "${it.pointNo} (${formatEn("%.1f", it.distanceM)} m)" } ?: "—")
                            append("\nسینه کار: ")
                            append(face?.let { "${it.extra.ifBlank { it.pointNo }} (${formatEn("%.1f", it.distanceM)} m)" } ?: "—")
                            append("\nنزدیک‌ترین اتفاق: ")
                            append(nearestEv?.let { "${it.type} (نقطه ${it.pointNo})" } ?: "—")
                        },
                        fontSize = 12.sp,
                        color = Color(0xFFB0BEC5)
                    )
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { saveDraftAsEvent() }) { Text("ثبت", color = color) }
                    TextButton(onClick = { copyReportText() }) { Text("گزارش", color = color) }
                }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("انصراف") } }
        )
    }

    if (showGotoDialog) {
        val numKb = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
        )
        fun applyGoto(e: Double, n: Double, msg: String) {
            gotoMarker = e to n
            if (canvasSize.x > 0f) {
                // مقیاس ۳ برابر نسبت به زوم فعلی
                val targetScale = (scale * 3f).coerceIn(0.01f, 5000f)
                scale = targetScale
                offset = Offset(
                    canvasSize.x / 2f - (e * scale).toFloat(),
                    canvasSize.y / 2f + (n * scale).toFloat()
                )
            }
            showGotoDialog = false
            status = msg
        }
        AlertDialog(
            onDismissRequest = { showGotoDialog = false },
            title = { Text("برو به") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdelOutlinedTextField(
                        gotoPointNo,
                        { gotoPointNo = it },
                        label = { Text("شماره نقطه") },
                        singleLine = true,
                        keyboardOptions = numKb,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AdelOutlinedTextField(
                        gotoKm,
                        { gotoKm = it },
                        label = { Text("کیلومتر") },
                        singleLine = true,
                        keyboardOptions = numKb,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AdelOutlinedTextField(
                        gotoLine,
                        { gotoLine = it },
                        label = { Text("E N یا Lat Lon (فاصله/ویرگول)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    AdelOutlinedTextField(
                        gotoZone,
                        { gotoZone = it },
                        label = { Text("زون UTM") },
                        singleLine = true,
                        keyboardOptions = numKb,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("اولویت: شماره نقطه → کیلومتر → مختصات", fontSize = 11.sp, color = Color(0xFF9E9E9E))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    // ۱) شماره نقطه
                    val pno = gotoPointNo.trim()
                    if (pno.isNotEmpty()) {
                        val pt = TunnelReportStore.findByPointNo(context, pno)
                            ?: TunnelReportStore.allPoints(context).firstOrNull {
                                it.pointNo == pno || it.pointNo.contains(pno)
                            }
                        if (pt != null && (pt.x != 0.0 || pt.y != 0.0)) {
                            applyGoto(pt.x, pt.y, "برو به نقطه ${pt.pointNo}")
                            return@TextButton
                        }
                        status = "نقطه یافت نشد"
                        return@TextButton
                    }
                    // ۲) کیلومتر
                    val kmVal = gotoKm.replace(',', '.').toDoubleOrNull()
                    if (kmVal != null) {
                        val pt = TunnelReportStore.findByKm(context, kmVal)
                        if (pt != null && (pt.x != 0.0 || pt.y != 0.0)) {
                            applyGoto(pt.x, pt.y, formatEn("برو به km %.3f (نقطه %s)", pt.km, pt.pointNo))
                            return@TextButton
                        }
                        status = "کیلومتر یافت نشد"
                        return@TextButton
                    }
                    // ۳) مختصات
                    val pr = CoordGoto.parse(gotoLine)
                    if (pr == null) {
                        status = "مختصات نامعتبر"
                        return@TextButton
                    }
                    val z = gotoZone.toIntOrNull() ?: zone
                    val (e, n, zz) = CoordGoto.toUtm(pr, z)
                    applyGoto(e, n, formatEn("برو به E=%.3f N=%.3f", e, n))
                }) { Text("برو", color = color) }
            },
            dismissButton = {
                TextButton(onClick = { showGotoDialog = false; gotoMarker = null }) { Text("بستن") }
            }
        )
    }

    infoTunnelPt?.let { p ->
        val coordTxt = formatEn("X=%.3f  Y=%.3f  Z=%.3f", p.x, p.y, p.z)
        val (lat, lon) = UtmGeo.toLatLon(p.x, p.y)
        val neshan = try { UtmGeo.neshanIntentUri(lat, lon) } catch (_: Throwable) {
            formatEn("https://nshn.ir/?lat=%.6f&lng=%.6f", lat, lon)
        }
        val ctxInfo = remember(p.km, p.pointNo) { TunnelReportStore.kmContext(context, p.km) }
        val nearestEv = remember(p.x, p.y, tunnelPts) {
            tunnelPts.filter { it.type.isNotBlank() && it.pointNo != p.pointNo }
                .minByOrNull { kotlin.math.hypot(it.x - p.x, it.y - p.y) }
        }
        AlertDialog(
            onDismissRequest = { infoTunnelPt = null },
            title = { Text("نقطه ${p.pointNo}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("کیلومتر ${formatEn("%.3f", p.km)}", fontSize = 14.sp)
                    if (p.type.isNotBlank()) {
                        Text(p.type, color = Color(0xFF7C8A6B), fontSize = 13.sp)
                    }
                    if (p.elevDiff.isNotBlank()) {
                        Text("اختلاف‌تراز: ${p.elevDiff}", fontSize = 12.sp)
                    }
                    if (p.slope.isNotBlank()) {
                        Text("شیب: ${p.slope}", fontSize = 12.sp)
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF1A1A1A),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(coordTxt, fontSize = 13.sp, color = Color.White)
                            Text("فاصله لمس ≤ ۵۰ cm", fontSize = 10.sp, color = Color(0xFF7C8A6B))
                        }
                    }
                    // فواصل: شفت طرفین، سینه کار، اتفاق
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF22262A),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("فواصل", color = color, fontSize = 12.sp)
                            val prevS = ctxInfo.prevShaft
                            val nextS = ctxInfo.nextShaft
                            Text(
                                "شفت قبل: " + (prevS?.let { "${it.label} (${formatEn("%.1f", it.distanceM)} m)" } ?: "—"),
                                fontSize = 12.sp, color = Color(0xFFB0BEC5)
                            )
                            Text(
                                "شفت بعد: " + (nextS?.let { "${it.label} (${formatEn("%.1f", it.distanceM)} m)" } ?: "—"),
                                fontSize = 12.sp, color = Color(0xFFB0BEC5)
                            )
                            val face = ctxInfo.prevReport ?: ctxInfo.nextReport
                            Text(
                                "سینه کار حفاری: " + (face?.let { "${it.extra.ifBlank { it.pointNo }} (${formatEn("%.1f", it.distanceM)} m)" } ?: "—"),
                                fontSize = 12.sp, color = Color(0xFFB0BEC5)
                            )
                            val coded = ctxInfo.prevCoded ?: ctxInfo.nextCoded
                            Text(
                                "نزدیک‌ترین اتفاق (کیلومتر): " + (coded?.let { "«${it.extra.ifBlank { it.label }}» ${it.pointNo} (${formatEn("%.1f", it.distanceM)} m)" } ?: "—"),
                                fontSize = 12.sp, color = Color(0xFFB0BEC5)
                            )
                            nearestEv?.let { ev ->
                                val dxy = kotlin.math.hypot(ev.x - p.x, ev.y - p.y)
                                Text(
                                    "نزدیک‌ترین اتفاق (مختصات): «${ev.type}» ${ev.pointNo} (${formatEn("%.2f", dxy)} m)",
                                    fontSize = 12.sp, color = Color(0xFFCE93D8)
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            try {
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(neshan)))
                            } catch (_: Exception) {}
                        }) { Text("مسیریاب نشان", color = color) }
                        TextButton(onClick = {
                            PendingNavigate.setUtm("نقطه ${p.pointNo}", p.x, p.y, 40)
                            infoTunnelPt = null
                            onNavigate(Routes.TOOL_LOCATION)
                        }) { Text("جهت‌یابی", color = color) }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        PendingTunnelLookup.openPointForEdit(p.pointNo)
                        infoTunnelPt = null
                        onNavigate(Routes.SURVEY_TUNNEL_EVENTS)
                    }) { Text("ویرایش", color = color) }
                    TextButton(onClick = { infoTunnelPt = null }) { Text("بستن") }
                }
            }
        )
}
}

private enum class TunnelBaseMap(val title: String) {
    NONE("پس‌زمینه ساده"),
    SATELLITE("ماهواره‌ای"),
    STREET("نقشه شهری / جاده‌ای")
}


private data class TunnelTileBmp(
    val image: androidx.compose.ui.graphics.ImageBitmap,
    val latNorth: Double, val latSouth: Double,
    val lonWest: Double, val lonEast: Double
)

private object TunnelTileCache {
    private const val MAX = 100
    private val cache = object : LinkedHashMap<String, TunnelTileBmp>(MAX, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TunnelTileBmp>?): Boolean = size > MAX
    }
    fun get(key: String) = synchronized(cache) { cache[key] }
    fun put(key: String, value: TunnelTileBmp) = synchronized(cache) { cache[key] = value }
}

private fun estimateTunnelZoom(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double, screenW: Float): Int {
    val lonDiff = (maxLon - minLon).absoluteValue.coerceAtLeast(1e-7)
    val raw = ln((360.0 * screenW / 256.0) / lonDiff) / ln(2.0)
    return raw.roundToInt().coerceIn(12, 20)
}

private fun tunnelLatLonToTile(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
    val n = 1 shl zoom
    val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
    val latRad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
    val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt().coerceIn(0, n - 1)
    return x to y
}

private fun tunnelTileToLatLon(x: Int, y: Int, zoom: Int): Pair<Double, Double> {
    val n = 1 shl zoom
    val lon = x.toDouble() / n * 360.0 - 180.0
    val lat = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * y / n))))
    return lat to lon
}

private suspend fun fetchTunnelTile(
    primary: String, fallback: String, x: Int, y: Int, zoom: Int, key: String
): TunnelTileBmp? = withContext(Dispatchers.IO) {
    TunnelTileCache.get(key)?.let { return@withContext it }
    for (url in listOf(primary, fallback)) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "AdelAssistant/1.0")
            }
            if (conn.responseCode !in 200..299) continue
            val tile = conn.inputStream.use { input ->
                val bmp = BitmapFactory.decodeStream(input) ?: return@use null
                val (latN, lonW) = tunnelTileToLatLon(x, y, zoom)
                val (latS, lonE) = tunnelTileToLatLon(x + 1, y + 1, zoom)
                TunnelTileBmp(bmp.asImageBitmap(), latN, latS, lonW, lonE)
            } ?: continue
            TunnelTileCache.put(key, tile)
            return@withContext tile
        } catch (_: Exception) {
        } finally {
            conn?.disconnect()
        }
    }
    null
}

private suspend fun loadTunnelTiles(
    minLat: Double, maxLat: Double, minLon: Double, maxLon: Double,
    zoom: Int, baseMap: TunnelBaseMap
): List<TunnelTileBmp> = coroutineScope {
    if (baseMap == TunnelBaseMap.NONE) return@coroutineScope emptyList()
    val (aX, aY) = tunnelLatLonToTile(minLat, minLon, zoom)
    val (bX, bY) = tunnelLatLonToTile(maxLat, maxLon, zoom)
    val minX = (min(aX, bX) - 1).coerceAtLeast(0)
    val maxX = max(aX, bX) + 1
    val minY = (min(aY, bY) - 1).coerceAtLeast(0)
    val maxY = max(aY, bY) + 1
    val coords = buildList {
        outer@ for (x in minX..maxX) for (y in minY..maxY) {
            if (size >= 64) break@outer
            add(x to y)
        }
    }
    coords.map { (x, y) ->
        async(Dispatchers.IO) {
            val key = "${baseMap.name}/$zoom/$x/$y"
            val primary = when (baseMap) {
                TunnelBaseMap.SATELLITE -> "https://mt1.google.com/vt/lyrs=s&x=$x&y=$y&z=$zoom"
                TunnelBaseMap.STREET -> "https://mt1.google.com/vt/lyrs=m&x=$x&y=$y&z=$zoom"
                else -> "https://mt1.google.com/vt/lyrs=s&x=$x&y=$y&z=$zoom"
            }
            val fallback = when (baseMap) {
                TunnelBaseMap.SATELLITE ->
                    "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$zoom/$y/$x"
                else ->
                    "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$zoom/$y/$x"
            }
            fetchTunnelTile(primary, fallback, x, y, zoom, key)
        }
    }.awaitAll().filterNotNull()
}


@Composable
private fun TunnelBenchmarkImportDialog(
    color: Color,
    context: android.content.Context,
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    var rows by remember {
        mutableStateOf(
            TunnelBenchmarkStore.all(context).map {
                it to true // ticked by default
            }.toMutableList()
        )
    }
    var message by remember { mutableStateOf("") }
    var selectMode by remember { mutableStateOf("all") } // all | none | range
    var rangeFrom by remember { mutableStateOf("") }
    var rangeTo by remember { mutableStateOf("") }

    fun applySelection(mode: String) {
        selectMode = mode
        when (mode) {
            "all" -> rows = rows.map { it.first to true }.toMutableList()
            "none" -> rows = rows.map { it.first to false }.toMutableList()
            "range" -> {
                val a = rangeFrom.trim()
                val b = rangeTo.trim()
                if (a.isBlank() || b.isBlank()) return
                rows = rows.map { (p, _) ->
                    val n = p.name.ifBlank { p.id }
                    val on = n >= a && n <= b || (n.toIntOrNull() != null && a.toIntOrNull() != null && b.toIntOrNull() != null &&
                        n.toInt() in a.toInt()..b.toInt())
                    p to on
                }.toMutableList()
            }
        }
    }

    val picker = rememberLauncherForActivityResult(FilePicker.contract()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val name = PointImport.resolveDisplayName(context, uri)
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@rememberLauncherForActivityResult
            val parsed = PointImport.readBytes(bytes, name)
            if (parsed.isEmpty()) {
                message = "نقطه‌ای خوانده نشد"
                return@rememberLauncherForActivityResult
            }
            val existingKeys = rows.map { (p, _) ->
                "${p.name.trim().lowercase()}|${"%.3f".format(java.util.Locale.US, p.x)}|${"%.3f".format(java.util.Locale.US, p.y)}"
            }.toSet()
            val base = System.currentTimeMillis()
            var added = 0
            val merged = rows.toMutableList()
            parsed.forEachIndexed { i, s ->
                val nm = s.id.ifBlank { "BM${i + 1}" }
                val key = "${nm.trim().lowercase()}|${"%.3f".format(java.util.Locale.US, s.x)}|${"%.3f".format(java.util.Locale.US, s.y)}"
                if (key in existingKeys) return@forEachIndexed
                val bp = TunnelBenchmarkPoint(
                    id = "bm${base}_$i",
                    name = nm,
                    x = s.x, y = s.y, z = s.z,
                    code = s.code
                )
                merged.add(bp to true)
                added++
            }
            rows = merged
            message = "افزوده شد: $added (تکراری‌ها رد شد) — جمع ${rows.size}"
        } catch (e: Exception) {
            message = "خطا: ${e.message}"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ورود نقاط بنچ‌مارک") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        picker.launch(FilePicker.POINTS)
                    }) { Text("فایل (GSI/TXT/…)") }
                    TextButton(onClick = { applySelection("all") }) { Text("همه") }
                    TextButton(onClick = { applySelection("none") }) { Text("هیچ") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    AdelOutlinedTextField(rangeFrom, { rangeFrom = it }, label = { Text("از") }, modifier = Modifier.weight(1f), singleLine = true)
                    AdelOutlinedTextField(rangeTo, { rangeTo = it }, label = { Text("تا") }, modifier = Modifier.weight(1f), singleLine = true)
                    TextButton(onClick = { applySelection("range") }) { Text("بازه") }
                }
                if (message.isNotBlank()) {
                    Text(message, color = Color(0xFF81C995), fontSize = 12.sp)
                }
                // هدر اکسلی
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("✓", modifier = Modifier.width(32.dp), fontSize = 11.sp)
                    Text("نام", modifier = Modifier.weight(1f), fontSize = 11.sp)
                    Text("X", modifier = Modifier.weight(1f), fontSize = 11.sp)
                    Text("Y", modifier = Modifier.weight(1f), fontSize = 11.sp)
                    Text("Z", modifier = Modifier.weight(1f), fontSize = 11.sp)
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(rows.size, key = { rows[it].first.id }) { idx ->
                        val (pt, checked) = rows[idx]
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    rows = rows.toMutableList().also { list ->
                                        list[idx] = pt to on
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            )
                            AdelOutlinedTextField(
                                value = pt.name,
                                onValueChange = { v ->
                                    rows = rows.toMutableList().also {
                                        it[idx] = pt.copy(name = v) to checked
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp)
                            )
                            AdelOutlinedTextField(
                                value = String.format(java.util.Locale.US, "%.3f", pt.x),
                                onValueChange = { v ->
                                    val d = v.toDoubleOrNullFa() ?: return@AdelOutlinedTextField
                                    rows = rows.toMutableList().also {
                                        it[idx] = pt.copy(x = d) to checked
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp)
                            )
                            AdelOutlinedTextField(
                                value = String.format(java.util.Locale.US, "%.3f", pt.y),
                                onValueChange = { v ->
                                    val d = v.toDoubleOrNullFa() ?: return@AdelOutlinedTextField
                                    rows = rows.toMutableList().also {
                                        it[idx] = pt.copy(y = d) to checked
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp)
                            )
                            AdelOutlinedTextField(
                                value = String.format(java.util.Locale.US, "%.3f", pt.z),
                                onValueChange = { v ->
                                    val d = v.toDoubleOrNullFa() ?: return@AdelOutlinedTextField
                                    rows = rows.toMutableList().also {
                                        it[idx] = pt.copy(z = d) to checked
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                singleLine = true,
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // فقط تیک‌خورده‌ها نگه داشته می‌شوند — بدون تیک = حذف
                val kept = rows.filter { it.second }.map { it.first }
                TunnelBenchmarkStore.saveAll(context, kept)
                onSaved()
                onDismiss()
            }) { Text("ثبت") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}

