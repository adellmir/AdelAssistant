package com.adel.assistant.ui.screens

import com.adel.assistant.ui.components.AdelOutlinedTextField

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adel.assistant.data.FileExport
import com.adel.assistant.data.FilePicker
import com.adel.assistant.data.ExportHub
import com.adel.assistant.data.ReportHub
import com.adel.assistant.data.PlumbColumn
import com.adel.assistant.data.PlumbNeighbor
import com.adel.assistant.data.PlumbProject
import com.adel.assistant.data.PlumbReading
import com.adel.assistant.data.PlumbStore
import com.adel.assistant.data.CalendarStore
import com.adel.assistant.ui.theme.Background
import com.adel.assistant.ui.appearanceScreenBg
import com.adel.assistant.ui.theme.ToolPrimary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlumbScreen(color: Color = ToolPrimary, onBack: () -> Unit) {
    val context = LocalContext.current
    var projects by remember { mutableStateOf(PlumbStore.loadAll(context)) }
    var name by remember { mutableStateOf("") }
    var client by remember { mutableStateOf("") }
    val todayJ = remember { CalendarStore.todayJalali() }
    var day by remember { mutableStateOf(todayJ.third.toString()) }
    var month by remember { mutableStateOf(todayJ.second.toString()) }
    var year by remember { mutableStateOf(todayJ.first.toString()) }
    var importMsg by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var openProject by remember { mutableStateOf<PlumbProject?>(null) }
    var openMode by remember { mutableStateOf("report") } // report | control

    fun refresh() { projects = PlumbStore.loadAll(context) }

    if (openProject != null) {
        PlumbWorkspace(
            project = openProject!!,
            mode = openMode,
            color = color,
            onBack = {
                PlumbStore.upsert(context, openProject!!)
                openProject = null
                refresh()
            },
            onSave = {
                PlumbStore.upsert(context, it)
                openProject = it
                refresh()
            },
            onSwitchMode = { m -> openMode = m }
        )
        return
    }

    val filtered = remember(projects, query) {
        val q = query.trim()
        val base = if (q.isBlank()) projects
        else projects.filter {
            it.name.contains(q, true) || it.client.contains(q, true)
        }
        base.sortedByDescending { it.updatedAt }
    }

    val numKb = KeyboardOptions(keyboardType = KeyboardType.Number)

    val csvPicker = rememberLauncherForActivityResult(FilePicker.contract()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val text = context.contentResolver.openInputStream(uri)?.use {
                BufferedReader(InputStreamReader(it)).readText()
            } ?: return@rememberLauncherForActivityResult
            val n = PlumbStore.importCsv(context, text)
            refresh()
            importMsg = if (n > 0) "$n پروژه از CSV خوانده شد" else "هیچ پروژه‌ای خوانده نشد"
        } catch (e: Exception) {
            importMsg = "خطا: ${e.message}"
        }
    }

    Column(
        Modifier.fillMaxSize().background(appearanceScreenBg()).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, null, tint = color)
            }
            Text("شاقولی", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                csvPicker.launch(arrayOf("text/*", "text/csv", "*/*"))
            }) { Text("ورود CSV", color = color) }
            TextButton(onClick = {
                val csv = PlumbStore.exportCsv(context)
                ExportHub.exportText(context, "plumb_projects.csv", csv, "text/csv")
            }) { Text("CSV", color = color) }
            TextButton(onClick = {
                try {
                    val bos = ByteArrayOutputStream()
                    ZipOutputStream(bos).use { zos ->
                        zos.putNextEntry(ZipEntry("plumb_projects.csv"))
                        zos.write(PlumbStore.exportCsv(context).toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                        zos.putNextEntry(ZipEntry("plumb_projects.json"))
                        zos.write(PlumbStore.exportJson(context).toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                    ExportHub.exportBytes(
                        context, "plumb_backup.zip", bos.toByteArray(), "application/zip"
                    )
                    importMsg = "زیپ پشتیبان ذخیره شد"
                } catch (e: Exception) {
                    importMsg = "خطا زیپ: ${e.message}"
                }
            }) { Text("ZIP", color = color) }
        }
        if (importMsg.isNotBlank()) {
            Text(importMsg, color = Color(0xFFB0B8A8), fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AdelOutlinedTextField(name, { name = it }, label = { Text("نام پروژه") }, modifier = Modifier.weight(1f), singleLine = true)
            AdelOutlinedTextField(client, { client = it }, label = { Text("کارفرما") }, modifier = Modifier.weight(1f), singleLine = true)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AdelOutlinedTextField(day, { day = it }, label = { Text("روز") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = numKb)
            AdelOutlinedTextField(month, { month = it }, label = { Text("ماه") }, modifier = Modifier.weight(1f), singleLine = true, keyboardOptions = numKb)
            AdelOutlinedTextField(year, { year = it }, label = { Text("سال") }, modifier = Modifier.weight(1.2f), singleLine = true, keyboardOptions = numKb)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    if (name.isBlank()) return@Button
                    val p = PlumbProject(
                        name = name.trim(),
                        client = client.trim(),
                        reportDay = day, reportMonth = month, reportYear = year
                    )
                    PlumbStore.upsert(context, p)
                    name = ""; client = ""
                    refresh()
                    openProject = p
                    openMode = "report"
                },
                colors = ButtonDefaults.buttonColors(containerColor = color),
                modifier = Modifier.weight(1f)
            ) { Text("ثبت") }
            OutlinedButton(
                onClick = { query = name.ifBlank { client } },
                modifier = Modifier.weight(1f)
            ) { Text("جستجو") }
        }
        Spacer(Modifier.height(8.dp))
        Text("پروژه‌ها (جدید → قدیم)", color = Color(0xFFAAB697), fontSize = 12.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            items(filtered, key = { it.id }) { p ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E241A)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, color = Color.White, fontWeight = FontWeight.Bold)
                                Text(p.client, color = Color(0xFF9BA888), fontSize = 12.sp)
                            }
                            TextButton(onClick = {
                                openProject = p
                                openMode = "report"
                            }) { Text("گزارش", color = color) }
                            TextButton(
                                onClick = {
                                    if (p.columns.isEmpty() || p.letterCount == 0) return@TextButton
                                    openProject = p
                                    openMode = "control"
                                },
                                enabled = p.letterCount > 0 && p.columns.isNotEmpty()
                            ) { Text("پایش", color = Color(0xFFFFB74D)) }
                        }
                        Text(
                            "گزارش: ${p.reportYear}/${p.reportMonth}/${p.reportDay}  ·  پایش: ${p.controlYear}/${p.controlMonth}/${p.controlDay}",
                            color = Color(0xFF7A8570),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlumbWorkspace(
    project: PlumbProject,
    mode: String,
    color: Color,
    onBack: () -> Unit,
    onSave: (PlumbProject) -> Unit,
    onSwitchMode: (String) -> Unit
) {
    val context = LocalContext.current
    var p by remember { mutableStateOf(project) }
    var needsGridSetup by remember {
        mutableStateOf(p.letterCount <= 0 || p.numberCount <= 0)
    }
    var showSettings by remember { mutableStateOf(false) }
    var axisPickMode by remember { mutableStateOf(false) } // انتخاب تقاطع A سپس B
    var workOrderPickMode by remember { mutableStateOf(false) }
    var workOrderStep by remember { mutableStateOf(0) }
    var workOrderA by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var workOrderB by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var editWorkOrderIdx by remember { mutableStateOf<Int?>(null) }
    var editWorkOrderText by remember { mutableStateOf("") }
    var axisPickStep by remember { mutableStateOf(0) } // 0=A 1=B
    var axisDraftA by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var axisDraftB by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pickColumns by remember { mutableStateOf(false) }
    var showNeighbors by remember { mutableStateOf(false) }
    var showHeight by remember { mutableStateOf(false) }
    var showAxisSpacing by remember { mutableStateOf(false) }
    var showAxisEdit by remember { mutableStateOf(false) }
    var showBeforeAfter by remember { mutableStateOf(false) }
    var editColumn by remember { mutableStateOf<PlumbColumn?>(null) }
    var message by remember { mutableStateOf("") }

    var scale by remember { mutableStateOf(80f) }
    var offset by remember { mutableStateOf(Offset(80f, 120f)) }

    val numKb = KeyboardOptions(keyboardType = KeyboardType.Number)
    val tol = p.toleranceMm()

    fun persist() {
        onSave(p)
        message = "ذخیره شد"
    }

    if (needsGridSetup) {
        var lc by remember { mutableStateOf(if (p.letterCount > 0) p.letterCount.toString() else "3") }
        var nc by remember { mutableStateOf(if (p.numberCount > 0) p.numberCount.toString() else "6") }
        var fac by remember { mutableStateOf(if (p.factor > 0) p.factor.toString() else "1") }
        var h by remember { mutableStateOf(p.heightM.toString()) }
        AlertDialog(
            onDismissRequest = { },
            title = { Text("تعریف محورها") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdelOutlinedTextField(lc, { lc = it }, label = { Text("محور حروف") }, singleLine = true, keyboardOptions = numKb)
                    AdelOutlinedTextField(nc, { nc = it }, label = { Text("محور عدد") }, singleLine = true, keyboardOptions = numKb)
                    AdelOutlinedTextField(fac, { fac = it }, label = { Text("ضریب") }, singleLine = true, keyboardOptions = numKb)
                    AdelOutlinedTextField(h, { h = it }, label = { Text("ارتفاع (m)") }, singleLine = true, keyboardOptions = numKb)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    p = p.copy(
                        letterCount = lc.toIntOrNull() ?: 3,
                        numberCount = nc.toIntOrNull() ?: 6,
                        factor = fac.replace(',', '.').toDoubleOrNull() ?: 1.0,
                        heightM = h.replace(',', '.').toDoubleOrNull() ?: 22.0
                    )
                    needsGridSetup = false
                    persist()
                }) { Text("تأیید") }
            }
        )
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF12150F))) {
        // نقشه
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(8f, 400f)
                        offset += pan
                    }
                }
                .pointerInput(pickColumns, axisPickMode, axisPickStep, workOrderPickMode, workOrderStep, p.columns, p.letterCount, p.numberCount, p.workOrders, scale, offset, mode) {
                    detectTapGestures { tap ->
                        val world = screenToWorld(tap, scale, offset)
                        if (axisPickMode) {
                            val ix = nearestIntersection(p, world)
                            if (ix != null) {
                                val (li, ni, name) = ix
                                if (axisPickStep == 0) {
                                    axisDraftA = li to ni
                                    axisPickStep = 1
                                    message = "A=$name — حالا تقاطع B را بزنید"
                                } else {
                                    axisDraftB = li to ni
                                    message = "B=$name — ثبت را بزنید"
                                }
                            }
                            return@detectTapGestures
                        }
                        if (workOrderPickMode) {
                            val ix = nearestIntersection(p, world)
                            if (ix != null) {
                                val (li, ni, name) = ix
                                if (workOrderStep == 0) {
                                    workOrderA = li to ni
                                    workOrderStep = 1
                                    message = "دستور کار: اول=$name — تقاطع دوم را بزنید"
                                } else {
                                    workOrderB = li to ni
                                    val a = workOrderA
                                    if (a != null) {
                                        p.workOrders.add(
                                            com.adel.assistant.data.PlumbWorkOrder(
                                                aLetter = a.first, aNumber = a.second,
                                                bLetter = li, bNumber = ni,
                                                label = "mm"
                                            )
                                        )
                                        persist()
                                        message = "دستور کار ثبت شد ($name)"
                                    }
                                    workOrderPickMode = false
                                    workOrderStep = 0
                                    workOrderA = null
                                    workOrderB = null
                                }
                            }
                            return@detectTapGestures
                        }
                        // لمس برچسب mm برای ویرایش
                        if (p.workOrdersVisible && p.workOrders.isNotEmpty()) {
                            p.workOrders.forEachIndexed { wi, wo ->
                                val (ax, ay) = intersectionWorld(p, wo.aLetter, wo.aNumber)
                                val (bx, by) = intersectionWorld(p, wo.bLetter, wo.bNumber)
                                val dx = bx - ax; val dy = by - ay
                                val len = kotlin.math.hypot(dx, dy)
                                if (len < 1e-6) return@forEachIndexed
                                val ux = dx / len; val uy = dy / len
                                val lx = -uy; val ly = ux
                                val off = 0.50
                                val mx = (ax + bx) / 2.0 + lx * off
                                val my = (ay + by) / 2.0 + ly * off
                                val sm = Offset((mx * scale + offset.x).toFloat(), (-my * scale + offset.y).toFloat())
                                val hitR = (0.35 * scale).toFloat().coerceIn(24f, 64f)
                                if (kotlin.math.hypot((sm.x - tap.x).toDouble(), (sm.y - tap.y).toDouble()) < hitR) {
                                    editWorkOrderIdx = wi
                                    val cur = wo.label.removeSuffix("mm").trim()
                                    editWorkOrderText = if (cur == "mm" || cur.isBlank()) "" else cur
                                    return@detectTapGestures
                                }
                            }
                        }
                        if (pickColumns) {
                            val hitCol = hitColumn(p, world, 0.15)
                            if (hitCol != null) {
                                p = p.copy(columns = p.columns.filter { it.name != hitCol.name }.toMutableList())
                                message = "ستون ${hitCol.name} حذف شد"
                            } else {
                                val ix = nearestIntersection(p, world)
                                if (ix != null) {
                                    val (li, ni, name) = ix
                                    if (p.columns.none { it.name == name }) {
                                        p = p.copy(
                                            columns = (p.columns + PlumbColumn(name, li, ni)).toMutableList()
                                        )
                                        message = "ستون $name اضافه شد"
                                    }
                                }
                            }
                            return@detectTapGestures
                        }
                        val col = hitColumn(p, world, 0.18)
                        if (col != null) {
                            editColumn = col
                        }
                    }
                }
        ) {
            val longIsLet = p.longIsLetters()
            val longN = p.longCount()
            val crossN = p.crossCount()
            fun longPos(i: Int) = if (longIsLet) p.letterAxisPos(i) else p.numberAxisPos(i)
            fun crossPos(j: Int) = if (longIsLet) p.numberAxisPos(j) else p.letterAxisPos(j)
            val maxX = if (longN > 0) longPos(longN - 1) else 0.0
            val maxY = if (crossN > 0) crossPos(crossN - 1) else 0.0

            fun w2s(x: Double, y: Double): Offset =
                Offset((x * scale + offset.x).toFloat(), (-y * scale + offset.y).toFloat())

            // محورها
            if (p.axesVisible && longN > 0 && crossN > 0) {
                for (i in 0 until longN) {
                    val x = longPos(i)
                    val a = w2s(x, 0.0)
                    val b = w2s(x, maxY)
                    // حروف زرد · عدد آبی کم‌رنگ
                    val axisCol = if (longIsLet) Color(0xFFFFEB3B) else Color(0xFF81D4FA)
                    drawLine(axisCol, a, b, 2.5f)
                    val label = if (longIsLet) PlumbStore.letterLabel(i) else (i + 1).toString()
                    val tp = w2s(x, maxY + 1.0)
                    drawContext.canvas.nativeCanvas.drawText(
                        label, tp.x, tp.y,
                        android.graphics.Paint().apply {
                            this.color = android.graphics.Color.WHITE
                            textSize = (0.40 * scale).toFloat().coerceIn(18f, 48f)
                            isAntiAlias = true
                            textAlign = android.graphics.Paint.Align.CENTER
                        }
                    )
                }
                for (j in 0 until crossN) {
                    val y = crossPos(j)
                    val a = w2s(0.0, y)
                    val b = w2s(maxX, y)
                    // cross: اگر long حروفی است پس cross عددی=آبی، وگرنه حروف=زرد
                    val axisCol = if (longIsLet) Color(0xFF81D4FA) else Color(0xFFFFEB3B)
                    drawLine(axisCol, a, b, 2.5f)
                    val label = if (longIsLet) (j + 1).toString() else PlumbStore.letterLabel(j)
                    val tp = w2s(maxX + 1.0, y)
                    drawContext.canvas.nativeCanvas.drawText(
                        label, tp.x, tp.y,
                        android.graphics.Paint().apply {
                            this.color = android.graphics.Color.WHITE
                            textSize = (0.40 * scale).toFloat().coerceIn(18f, 48f)
                            isAntiAlias = true
                        }
                    )
                }
            }

            // خط محور رفرنس فقط هنگام ویرایش/انتخاب
            run {
                if (!axisPickMode) return@run
                val aL = axisDraftA?.first ?: p.axisALetter
                val aN = axisDraftA?.second ?: p.axisANumber
                val bL = axisDraftB?.first ?: p.axisBLetter
                val bN = axisDraftB?.second ?: p.axisBNumber
                if (aL >= 0 && aN >= 0 && bL >= 0 && bN >= 0) {
                    val (ax, ay) = intersectionWorld(p, aL, aN)
                    val (bx, by) = intersectionWorld(p, bL, bN)
                    val pa = w2s(ax, ay)
                    val pb = w2s(bx, by)
                    drawLine(Color(0xFFFFEB3B), pa, pb, 4f)
                    // برچسب A / B
                    drawContext.canvas.nativeCanvas.drawText(
                        "A", pa.x, pa.y - 12f,
                        android.graphics.Paint().apply {
                            this.color = android.graphics.Color.YELLOW
                            textSize = 28f
                            isAntiAlias = true
                        }
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "B", pb.x, pb.y - 12f,
                        android.graphics.Paint().apply {
                            this.color = android.graphics.Color.YELLOW
                            textSize = 28f
                            isAntiAlias = true
                        }
                    )
                }
            }


            // دستور کار: خط موازی ۵۰cm چپ، فلش ۳۰cm، برچسب mm
            if (p.workOrdersVisible) {
                p.workOrders.forEachIndexed { wi, wo ->
                    if (wo.aLetter < 0 || wo.bLetter < 0) return@forEachIndexed
                    val (ax, ay) = intersectionWorld(p, wo.aLetter, wo.aNumber)
                    val (bx, by) = intersectionWorld(p, wo.bLetter, wo.bNumber)
                    val dx = bx - ax
                    val dy = by - ay
                    val len = kotlin.math.hypot(dx, dy)
                    if (len < 1e-6) return@forEachIndexed
                    val ux = dx / len
                    val uy = dy / len
                    // چپ در دستگاه y-بالا: (-uy, ux)
                    val lx = -uy
                    val ly = ux
                    val off = 0.50 // متر
                    val x1 = ax + lx * off
                    val y1 = ay + ly * off
                    val x2 = bx + lx * off
                    val y2 = by + ly * off
                    val s1 = w2s(x1, y1)
                    val s2 = w2s(x2, y2)
                    drawLine(Color(0xFFE0E0E0), s1, s2, 3f)
                    // فلش ۳۰cm در انتهای جهت ۱→۲
                    val arr = 0.30
                    val tip = w2s(x2, y2)
                    val base = w2s(x2 - ux * arr, y2 - uy * arr)
                    val px = -uy
                    val py = ux
                    val wing = 0.10
                    val left = w2s(x2 - ux * arr + px * wing, y2 - uy * arr + py * wing)
                    val right = w2s(x2 - ux * arr - px * wing, y2 - uy * arr - py * wing)
                    drawLine(Color(0xFFE0E0E0), tip, left, 3f)
                    drawLine(Color(0xFFE0E0E0), tip, right, 3f)
                    drawLine(Color(0xFFE0E0E0), left, right, 2f)
                    // متن mm در وسط خط — سایز ۳۰cm
                    val mx = (x1 + x2) / 2.0
                    val my = (y1 + y2) / 2.0
                    val sm = w2s(mx, my)
                    val textH = (0.30 * scale).toFloat().coerceIn(16f, 56f)
                    drawContext.canvas.nativeCanvas.drawText(
                        wo.label.ifBlank { "mm" },
                        sm.x,
                        sm.y - 4f,
                        android.graphics.Paint().apply {
                            this.color = android.graphics.Color.WHITE
                            textSize = textH
                            isAntiAlias = true
                            textAlign = android.graphics.Paint.Align.CENTER
                            isFakeBoldText = true
                        }
                    )
                }
            }

            // همسایه / خیابان
            fun edgeLabel(n: PlumbNeighbor, pos: Offset, vertical: Boolean = false) {
                val t = when {
                    n.street.isNotBlank() -> if (n.street.startsWith("خیابان")) n.street else "خیابان ${n.street}"
                    n.isNeighbor -> "همسایه"
                    else -> return
                }
                val paint = android.graphics.Paint().apply {
                    this.color = android.graphics.Color.rgb(255, 213, 79)
                    textSize = (0.35 * scale).toFloat().coerceIn(14f, 40f)
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                val canvas = drawContext.canvas.nativeCanvas
                if (vertical) {
                    canvas.save()
                    canvas.rotate(-90f, pos.x, pos.y)
                    canvas.drawText(t, pos.x, pos.y, paint)
                    canvas.restore()
                } else {
                    canvas.drawText(t, pos.x, pos.y, paint)
                }
            }
            edgeLabel(p.topN, w2s(maxX / 2, maxY + 2.2), false)
            edgeLabel(p.bottomN, w2s(maxX / 2, -1.5), false)
            edgeLabel(p.rightN, w2s(maxX + 2.2, maxY / 2), true)
            edgeLabel(p.leftN, w2s(-2.0, maxY / 2), true)

            // بردار محور نقطه۱(A)→نقطه۲(B) برای جهت فلش‌ها — در فضای صفحه (y رو به پایین)
            // لاین مثبت: فلش ۲→۱ | لاین منفی: فلش ۱→۲
            // افست/رفرنس مثبت: چپِ محور ۱→۲ | منفی: راستِ محور ۱→۲
            val (axisUx, axisUy, axisLeftX, axisLeftY) = if (p.hasAxis()) {
                val (ax, ay) = intersectionWorld(p, p.axisALetter, p.axisANumber)
                val (bx, by) = intersectionWorld(p, p.axisBLetter, p.axisBNumber)
                val dx = bx - ax
                val dy = by - ay
                val len = hypot(dx, dy).coerceAtLeast(1e-9)
                val wUx = (dx / len).toFloat()
                val wUy = (dy / len).toFloat()
                // جهت ۱→۲ روی صفحه (y معکوس)
                val sUx = wUx
                val sUy = -wUy
                // چپِ جهت ۱→۲ در صفحه (چرخش ۹۰° پادساعت‌گرد با y رو به پایین): (-sUy, sUx)
                val leftX = -sUy
                val leftY = sUx
                arrayOf(sUx, sUy, leftX, leftY)
            } else {
                // پیش‌فرض: محور رو به بالا در صفحه → لاین بالا/پایین؛ چپ = غرب
                arrayOf(0f, -1f, -1f, 0f)
            }
            val aUx = axisUx; val aUy = axisUy
            val aLeftX = axisLeftX; val aLeftY = axisLeftY

            // ستون‌ها
            p.columns.forEach { col ->
                val (cx, cy) = columnWorld(p, col)
                val half = 0.10
                val tl = w2s(cx - half, cy + half)
                val br = w2s(cx + half, cy - half)
                val left = min(tl.x, br.x)
                val top = min(tl.y, br.y)
                val w = abs(br.x - tl.x)
                val h = abs(br.y - tl.y)
                if (col.isWallPlumb) {
                    drawRect(
                        Color.Black,
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(w, h)
                    )
                    drawRect(
                        Color.White,
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(w, h),
                        style = Stroke(2f)
                    )
                } else {
                    drawRect(
                        Color(0xFF4FC3F7),
                        topLeft = Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(w, h),
                        style = Stroke(2.5f)
                    )
                }
                drawContext.canvas.nativeCanvas.drawText(
                    col.name, w2s(cx, cy).x, w2s(cx, cy).y + 6f,
                    android.graphics.Paint().apply {
                        this.color = if (col.isWallPlumb) android.graphics.Color.WHITE else android.graphics.Color.WHITE
                        textSize = (0.10 * scale).toFloat().coerceIn(10f, 28f)
                        textAlign = android.graphics.Paint.Align.CENTER
                        isAntiAlias = true
                        isFakeBoldText = col.isWallPlumb
                    }
                )

                val reading = if (mode == "control") col.control else col.report
                val refMm = reading.computedRefMm()
                val lineMm = reading.computedLineMm()
                val textH = (if (showBeforeAfter) 0.15f else 0.20f) * scale

                fun drawRef(mm: Double, gray: Boolean, aboveExtra: Float) {
                    val out = PlumbStore.isOutOfTol(mm, tol)
                    val colr = when {
                        gray -> android.graphics.Color.GRAY
                        out -> android.graphics.Color.RED
                        else -> android.graphics.Color.GREEN
                    }
                    val pos = w2s(cx, cy + half + 0.01)
                    val y = pos.y - aboveExtra
                    val label = if (gray) "(${fmtMm(mm)})" else fmtMm(mm)
                    drawContext.canvas.nativeCanvas.drawText(
                        label, pos.x, y,
                        android.graphics.Paint().apply {
                            this.color = colr
                            textSize = textH.coerceIn(12f, 36f)
                            textAlign = android.graphics.Paint.Align.CENTER
                            isAntiAlias = true
                        }
                    )
                    // فلش افست/رفرنس: مثبت → راستِ محور ۱→۲ ، منفی → چپِ محور ۱→۲ (برعکس قبل)
                    val ay = y - textH * 0.7f
                    val sign = if (mm >= 0) -1f else 1f
                    val tip = Offset(pos.x + sign * aLeftX * 28f, ay + sign * aLeftY * 28f)
                    drawArrow(Offset(pos.x, ay), tip, Color(colr))
                }

                fun drawLineVal(mm: Double, gray: Boolean, rightExtra: Float) {
                    val out = PlumbStore.isOutOfTol(mm, tol)
                    val colr = when {
                        gray -> android.graphics.Color.GRAY
                        out -> android.graphics.Color.RED
                        else -> android.graphics.Color.GREEN
                    }
                    val pos = w2s(cx + half + 0.01, cy)
                    val x = pos.x + rightExtra
                    val label = if (gray) "(${fmtMm(mm)})" else fmtMm(mm)
                    drawContext.canvas.nativeCanvas.save()
                    drawContext.canvas.nativeCanvas.rotate(-90f, x, pos.y)
                    drawContext.canvas.nativeCanvas.drawText(
                        label, x, pos.y,
                        android.graphics.Paint().apply {
                            this.color = colr
                            textSize = textH.coerceIn(12f, 36f)
                            textAlign = android.graphics.Paint.Align.CENTER
                            isAntiAlias = true
                        }
                    )
                    drawContext.canvas.nativeCanvas.restore()
                    // فلش لاین: مثبت → از ۱ به ۲ ، منفی → از ۲ به ۱ (برعکس قبل)
                    val sign = if (mm >= 0) 1f else -1f
                    val tip = Offset(x + 8f + sign * aUx * 28f, pos.y + sign * aUy * 28f)
                    drawArrow(Offset(x + 8f, pos.y), tip, Color(colr))
                }

                if (showBeforeAfter) {
                    col.report.computedRefMm()?.let { drawRef(it, true, textH * 2.2f) }
                    refMm?.let { drawRef(it, false, textH * 1.0f) }
                    col.report.computedLineMm()?.let { drawLineVal(it, true, textH * 2.2f) }
                    lineMm?.let { drawLineVal(it, false, textH * 1.0f) }
                } else {
                    refMm?.let { drawRef(it, false, textH * 1.0f) }
                    lineMm?.let { drawLineVal(it, false, textH * 1.0f) }
                }
            }
        }

        // نوار بالا
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Color(0xCC1A1F16))
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                persist()
                onBack()
            }) { Icon(Icons.Filled.ArrowBack, null, tint = Color.White) }
            Text(
                "${p.name} · ${if (mode == "report") "گزارش" else "کنترل"}",
                color = Color.White,
                modifier = Modifier.weight(1f),
                fontSize = 14.sp
            )
            if (pickColumns) {
                TextButton(onClick = {
                    pickColumns = false
                    persist()
                    message = "ستون‌ها ثبت شد"
                }) { Text("ثبت", color = Color(0xFF81C995)) }
            }
            IconButton(onClick = { showSettings = true }) {
                Icon(Icons.Filled.Settings, null, tint = Color.White)
            }
        }

        if (message.isNotBlank()) {
            Text(
                message,
                color = Color(0xFFB0B8A8),
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
            )
        }
    }


    // نوار انتخاب محور
    if (axisPickMode) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xCC2A3A20))
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                when {
                    axisPickStep == 0 -> "محور: تقاطع A را انتخاب کنید"
                    axisDraftB == null -> "محور: تقاطع B را انتخاب کنید"
                    else -> "A=${axisDraftA?.let { "${PlumbStore.letterLabel(it.first)}${it.second + 1}" }} → B=${axisDraftB?.let { "${PlumbStore.letterLabel(it.first)}${it.second + 1}" }}"
                },
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                val a = axisDraftA
                val b = axisDraftB
                if (a != null && b != null) {
                    p = p.copy(
                        axisALetter = a.first, axisANumber = a.second,
                        axisBLetter = b.first, axisBNumber = b.second
                    )
                    persist()
                    message = "محور ثبت شد"
                    axisPickMode = false
                } else message = "هر دو نقطه A و B لازم است"
            }) { Text("ثبت", color = Color(0xFF81C784)) }
            TextButton(onClick = {
                axisDraftA = null
                axisDraftB = null
                axisPickStep = 0
                p = p.copy(axisALetter = -1, axisANumber = -1, axisBLetter = -1, axisBNumber = -1)
                persist()
                message = "محور پاک شد"
            }) { Text("ریست", color = Color(0xFFFF8A65)) }
            TextButton(onClick = { axisPickMode = false }) { Text("بستن", color = Color.White) }
        }
    }

    // تنظیمات

    if (showAxisSpacing) {
        val lCount = (p.letterCount - 1).coerceAtLeast(0)
        val nCount = (p.numberCount - 1).coerceAtLeast(0)
        val defL = if (p.longIsLetters()) 1.0 else p.factor.coerceAtLeast(0.01)
        val defN = if (p.longIsLetters()) p.factor.coerceAtLeast(0.01) else 1.0
        val letterFields = remember(p.id, p.letterCount) {
            mutableStateListOf(*Array(lCount) { i ->
                (p.letterGaps.getOrNull(i) ?: defL).toString()
            })
        }
        val numberFields = remember(p.id, p.numberCount) {
            mutableStateListOf(*Array(nCount) { i ->
                (p.numberGaps.getOrNull(i) ?: defN).toString()
            })
        }
        AlertDialog(
            onDismissRequest = { showAxisSpacing = false },
            title = { Text("فواصل محوری (متر)") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (lCount > 0) {
                        Text("بین محورهای حرفی", fontSize = 13.sp)
                        for (i in 0 until lCount) {
                            val a = PlumbStore.letterLabel(i)
                            val b = PlumbStore.letterLabel(i + 1)
                            AdelOutlinedTextField(
                                value = letterFields.getOrElse(i) { defL.toString() },
                                onValueChange = { v -> if (i < letterFields.size) letterFields[i] = v },
                                label = { Text("$a ↔ $b") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (nCount > 0) {
                        Text("بین محورهای عددی", fontSize = 13.sp)
                        for (i in 0 until nCount) {
                            AdelOutlinedTextField(
                                value = numberFields.getOrElse(i) { defN.toString() },
                                onValueChange = { v -> if (i < numberFields.size) numberFields[i] = v },
                                label = { Text("${i + 1} ↔ ${i + 2}") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    if (lCount == 0 && nCount == 0) {
                        Text("تعداد محور کافی نیست")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val lg = letterFields.map { it.replace(',', '.').toDoubleOrNull() ?: defL }.toMutableList()
                    val ng = numberFields.map { it.replace(',', '.').toDoubleOrNull() ?: defN }.toMutableList()
                    p = p.copy(letterGaps = lg, numberGaps = ng)
                    persist()
                    showAxisSpacing = false
                    message = "فواصل محوری اعمال شد"
                }) { Text("تأیید") }
            },
            dismissButton = {
                TextButton(onClick = { showAxisSpacing = false }) { Text("لغو") }
            }
        )
    }


    if (editWorkOrderIdx != null) {
        AlertDialog(
            onDismissRequest = { editWorkOrderIdx = null },
            title = { Text("مقدار mm") },
            text = {
                AdelOutlinedTextField(
                    value = editWorkOrderText,
                    onValueChange = { editWorkOrderText = it },
                    label = { Text("عدد (مثلاً ۵۰)") },
                    singleLine = true,
                    keyboardOptions = numKb
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val idx = editWorkOrderIdx
                    if (idx != null && idx in p.workOrders.indices) {
                        val n = editWorkOrderText.trim()
                        p.workOrders[idx].label = if (n.isBlank()) "mm" else {
                            val digits = n.removeSuffix("mm").trim()
                            if (digits.isEmpty()) "mm" else "${digits}mm"
                        }
                        persist()
                    }
                    editWorkOrderIdx = null
                }) { Text("ثبت") }
            },
            dismissButton = {
                TextButton(onClick = { editWorkOrderIdx = null }) { Text("لغو") }
            }
        )
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("تنظیمات") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val settingsItems = listOf<Pair<String, () -> Unit>>(
                        "تعیین ستون‌ها" to {
                            pickColumns = true
                            showSettings = false
                            message = "لمس تقاطع = افزودن · لمس مربع = حذف · سپس ثبت"
                        },
                        "ویرایش محور" to {
                            showAxisEdit = true
                            showSettings = false
                        },
                        "فواصل محوری" to {
                            if (p.letterCount < 2 && p.numberCount < 2) {
                                message = "ابتدا تعداد محورها را در ویرایش محور مشخص کنید"
                            } else {
                                showAxisSpacing = true
                            }
                            showSettings = false
                        },
                        (if (p.axesVisible) "عدم نمایش محورها" else "نمایش محورها") to {
                            p = p.copy(axesVisible = !p.axesVisible)
                            persist()
                            showSettings = false
                        },
                        "صدور DXF" to {
                            val dxf = buildPlumbDxf(p, mode, showBeforeAfter)
                            ExportHub.exportText(context, "${p.name}_plumb.dxf", dxf, "application/dxf")
                            showSettings = false
                            message = "DXF ذخیره شد"
                        },
                        "دستور کار" to {
                            workOrderPickMode = true
                            workOrderStep = 0
                            workOrderA = null
                            workOrderB = null
                            showSettings = false
                            message = "دستور کار: تقاطع اول را انتخاب کنید"
                        },
                        (if (p.workOrdersVisible) "عدم نمایش دستور کار" else "نمایش دستور کار") to {
                            p.workOrdersVisible = !p.workOrdersVisible
                            persist()
                            showSettings = false
                        },
                        (if (mode == "report") "برو به کنترل" else "برو به گزارش") to {
                            if (mode == "report" && p.columns.isEmpty()) {
                                message = "ابتدا ستون‌ها را در گزارش تعیین کنید"
                            } else {
                                if (mode == "report") {
                                    if (p.controlYear.isBlank()) {
                                        p = p.copy(
                                            controlDay = p.reportDay,
                                            controlMonth = p.reportMonth,
                                            controlYear = p.reportYear
                                        )
                                    }
                                    persist()
                                    onSwitchMode("control")
                                } else {
                                    onSwitchMode("report")
                                }
                            }
                            showSettings = false
                        },
                        "قبل و بعد" to {
                            showBeforeAfter = !showBeforeAfter
                            showSettings = false
                            message = if (showBeforeAfter) "نمایش قبل و بعد" else "نمایش تک‌حالت"
                        },
                        "محل خیابان / همسایه" to {
                            showNeighbors = true
                            showSettings = false
                        },
                        "ارتفاع" to {
                            showHeight = true
                            showSettings = false
                        },
                        "محور (رفرنس)" to {
                            axisPickMode = true
                            axisPickStep = 0
                            axisDraftA = if (p.hasAxis()) p.axisALetter to p.axisANumber else null
                            axisDraftB = if (p.hasAxis()) p.axisBLetter to p.axisBNumber else null
                            showSettings = false
                            message = "تقاطع A را روی شبکه بزنید"
                        },
                        "ریست" to {
                            p = p.copy(
                                letterCount = 0, numberCount = 0, factor = 1.0,
                                letterGaps = mutableListOf(), numberGaps = mutableListOf(),
                                columns = mutableListOf(), heightM = 22.0
                            )
                            needsGridSetup = true
                            persist()
                            showSettings = false
                        },
                        "حذف پروژه" to {
                            PlumbStore.delete(context, p.id)
                            showSettings = false
                            message = "پروژه حذف شد"
                            onBack()
                        }
                    )
                    settingsItems.forEach { item ->
                        TextButton(onClick = item.second, modifier = Modifier.fillMaxWidth()) {
                            Text(item.first, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) { Text("بستن") }
            }
        )
    }

    if (showAxisEdit) {
        var lc by remember { mutableStateOf(p.letterCount.toString()) }
        var nc by remember { mutableStateOf(p.numberCount.toString()) }
        var fac by remember { mutableStateOf(p.factor.toString()) }
        AlertDialog(
            onDismissRequest = { showAxisEdit = false },
            title = { Text("ویرایش محور") },
            text = {
                Column {
                    AdelOutlinedTextField(lc, { lc = it }, label = { Text("محور حروف") }, keyboardOptions = numKb, singleLine = true)
                    AdelOutlinedTextField(nc, { nc = it }, label = { Text("محور عدد") }, keyboardOptions = numKb, singleLine = true)
                    AdelOutlinedTextField(fac, { fac = it }, label = { Text("ضریب") }, keyboardOptions = numKb, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    p = p.copy(
                        letterCount = lc.toIntOrNull() ?: p.letterCount,
                        numberCount = nc.toIntOrNull() ?: p.numberCount,
                        factor = fac.replace(',', '.').toDoubleOrNull() ?: p.factor
                    )
                    // حذف ستون‌های خارج از محدوده
                    p = p.copy(columns = p.columns.filter {
                        it.letterIdx < p.letterCount && it.numberIdx < p.numberCount
                    }.toMutableList())
                    persist()
                    showAxisEdit = false
                }) { Text("اعمال") }
            },
            dismissButton = { TextButton(onClick = { showAxisEdit = false }) { Text("انصراف") } }
        )
    }

    if (showHeight) {
        var h by remember { mutableStateOf(p.heightM.toString()) }
        AlertDialog(
            onDismissRequest = { showHeight = false },
            title = { Text("ارتفاع (m)") },
            text = {
                Column {
                    AdelOutlinedTextField(h, { h = it }, keyboardOptions = numKb, singleLine = true)
                    Text(
                        "حد مجاز ≈ ${String.format(Locale.US, "%.0f", (h.replace(',', '.').toDoubleOrNull() ?: 22.0) / 600.0 * 1000)} mm",
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    p = p.copy(heightM = h.replace(',', '.').toDoubleOrNull() ?: 22.0)
                    persist()
                    showHeight = false
                }) { Text("ثبت") }
            },
            dismissButton = { TextButton(onClick = { showHeight = false }) { Text("انصراف") } }
        )
    }

    if (showNeighbors) {
        var topS by remember { mutableStateOf(p.topN.street) }
        var topN by remember { mutableStateOf(p.topN.isNeighbor) }
        var botS by remember { mutableStateOf(p.bottomN.street) }
        var botN by remember { mutableStateOf(p.bottomN.isNeighbor) }
        var rightS by remember { mutableStateOf(p.rightN.street) }
        var rightN by remember { mutableStateOf(p.rightN.isNeighbor) }
        var leftS by remember { mutableStateOf(p.leftN.street) }
        var leftN by remember { mutableStateOf(p.leftN.isNeighbor) }
        AlertDialog(
            onDismissRequest = { showNeighbors = false },
            title = { Text("خیابان / همسایه") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("بالا", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(topN, { topN = it })
                        Text("همسایه")
                        AdelOutlinedTextField(topS, { topS = it }, label = { Text("خیابان") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    Text("پایین", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(botN, { botN = it })
                        Text("همسایه")
                        AdelOutlinedTextField(botS, { botS = it }, label = { Text("خیابان") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    Text("راست", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(rightN, { rightN = it })
                        Text("همسایه")
                        AdelOutlinedTextField(rightS, { rightS = it }, label = { Text("خیابان") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    Text("چپ", fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(leftN, { leftN = it })
                        Text("همسایه")
                        AdelOutlinedTextField(leftS, { leftS = it }, label = { Text("خیابان") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    p = p.copy(
                        topN = PlumbNeighbor(topN, topS),
                        bottomN = PlumbNeighbor(botN, botS),
                        rightN = PlumbNeighbor(rightN, rightS),
                        leftN = PlumbNeighbor(leftN, leftS)
                    )
                    persist()
                    showNeighbors = false
                }) { Text("ثبت") }
            },
            dismissButton = { TextButton(onClick = { showNeighbors = false }) { Text("انصراف") } }
        )
    }

    editColumn?.let { col ->
        val reading = if (mode == "control") col.control else col.report
        var refB by remember(col.name, mode) { mutableStateOf(reading.refBottom?.toString() ?: "") }
        var refT by remember(col.name, mode) { mutableStateOf(reading.refTop?.toString() ?: "") }
        var refV by remember(col.name, mode) { mutableStateOf(reading.refValueMm?.toString() ?: "") }
        var lineB by remember(col.name, mode) { mutableStateOf(reading.lineBottom?.toString() ?: "") }
        var lineT by remember(col.name, mode) { mutableStateOf(reading.lineTop?.toString() ?: "") }
        var lineV by remember(col.name, mode) { mutableStateOf(reading.lineValueMm?.toString() ?: "") }
        var wallPlumb by remember(col.name) { mutableStateOf(col.isWallPlumb) }
        fun signedFilter(s: String): String {
            val t = s.replace('٫', '.').replace(',', '.').replace('−', '-').replace('–', '-')
            if (t == "-" || t == "." || t == "-.") return t
            val sb = StringBuilder()
            var dot = false
            var seenDigit = false
            for (ch in t) {
                when {
                    ch == '-' && sb.isEmpty() -> sb.append(ch)
                    ch.isDigit() -> { sb.append(ch); seenDigit = true }
                    ch == '.' && !dot -> { sb.append(ch); dot = true }
                }
            }
            return sb.toString()
        }

        fun d(s: String) = s.replace(',', '.').toDoubleOrNull()
        // auto delta
        LaunchedEffect(refB, refT) {
            val b = d(refB); val t = d(refT)
            if (b != null && t != null && refV.isBlank()) {
                // show computed in placeholder only via derived
            }
        }

        AlertDialog(
            onDismissRequest = { editColumn = null },
            title = { Text("ستون ${col.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("افست (m) — مقدار mm", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AdelOutlinedTextField(refT, { refT = signedFilter(it) }, label = { Text("بالا") }, modifier = Modifier.weight(1f).height(56.dp), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
                        AdelOutlinedTextField(refB, { refB = signedFilter(it) }, label = { Text("پایین") }, modifier = Modifier.weight(1f).height(56.dp), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
                        AdelOutlinedTextField(
                            refV.ifBlank {
                                val b = d(refB); val t = d(refT)
                                if (b != null && t != null) String.format(Locale.US, "%.1f", (t - b) * 1000) else ""
                            },
                            { refV = signedFilter(it) },
                            label = { Text("مقدار") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
                        )
                    }
                    Text("لاین (m) — مقدار mm", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AdelOutlinedTextField(lineT, { lineT = signedFilter(it) }, label = { Text("بالا") }, modifier = Modifier.weight(1f).height(56.dp), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
                        AdelOutlinedTextField(lineB, { lineB = signedFilter(it) }, label = { Text("پایین") }, modifier = Modifier.weight(1f).height(56.dp), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
                        AdelOutlinedTextField(
                            lineV.ifBlank {
                                val b = d(lineB); val t = d(lineT)
                                if (b != null && t != null) String.format(Locale.US, "%.1f", (t - b) * 1000) else ""
                            },
                            { lineV = signedFilter(it) },
                            label = { Text("مقدار") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wallPlumb, onCheckedChange = { wallPlumb = it })
                        Text("دیوار شاقولی", fontSize = 13.sp)
                    }
                    Text("حد مجاز ±${String.format(Locale.US, "%.0f", tol)} mm", fontSize = 11.sp, color = Color.Gray)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val rb = d(refB); val rt = d(refT)
                    val lb = d(lineB); val lt = d(lineT)
                    var rv = d(refV)
                    var lv = d(lineV)
                    if (rv == null && rb != null && rt != null) rv = (rt - rb) * 1000
                    if (lv == null && lb != null && lt != null) lv = (lt - lb) * 1000
                    val newR = PlumbReading(rb, rt, lb, lt, rv, lv)
                    p = p.copy(
                        columns = p.columns.map {
                            if (it.name != col.name) it
                            else if (mode == "control") it.copy(control = newR, isWallPlumb = wallPlumb)
                            else it.copy(report = newR, isWallPlumb = wallPlumb)
                        }.toMutableList()
                    )
                    if (mode == "control" && p.controlYear.isBlank()) {
                        p = p.copy(controlDay = dayNow(), controlMonth = monthNow(), controlYear = yearNow())
                    }
                    persist()
                    editColumn = null
                }) { Text("ثبت") }
            },
            dismissButton = { TextButton(onClick = { editColumn = null }) { Text("انصراف") } }
        )
    }
}

private fun dayNow() = ""
private fun monthNow() = ""
private fun yearNow() = ""

private fun fmtMm(v: Double) = String.format(Locale.US, "%.0f", kotlin.math.abs(v))

private fun screenToWorld(tap: Offset, scale: Float, offset: Offset): Pair<Double, Double> {
    val x = (tap.x - offset.x) / scale
    val y = -(tap.y - offset.y) / scale
    return x.toDouble() to y.toDouble()
}

private fun intersectionWorld(p: PlumbProject, letterIdx: Int, numberIdx: Int): Pair<Double, Double> =
    p.worldXY(letterIdx, numberIdx)

private fun columnWorld(p: PlumbProject, col: PlumbColumn): Pair<Double, Double> =
    p.worldXY(col.letterIdx, col.numberIdx)

private fun nearestIntersection(p: PlumbProject, world: Pair<Double, Double>): Triple<Int, Int, String>? {
    if (p.letterCount <= 0 || p.numberCount <= 0) return null
    var best: Triple<Int, Int, String>? = null
    var bestD = 0.25
    for (li in 0 until p.letterCount) {
        for (ni in 0 until p.numberCount) {
            val (x, y) = p.worldXY(li, ni)
            val d = hypot(world.first - x, world.second - y)
            if (d < bestD) {
                bestD = d
                val name = PlumbStore.letterLabel(li) + (ni + 1)
                best = Triple(li, ni, name)
            }
        }
    }
    return best
}

private fun hitColumn(p: PlumbProject, world: Pair<Double, Double>, tol: Double): PlumbColumn? {
    var best: PlumbColumn? = null
    var bestD = tol
    p.columns.forEach { c ->
        val (x, y) = columnWorld(p, c)
        val d = hypot(world.first - x, world.second - y)
        if (d < bestD) {
            bestD = d
            best = c
        }
    }
    return best
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrow(from: Offset, to: Offset, color: Color) {
    drawLine(color, from, to, 3f)
    val dx = to.x - from.x
    val dy = to.y - from.y
    val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    val ux = dx / len
    val uy = dy / len
    val px = -uy
    val py = ux
    val tip = to
    val left = Offset(tip.x - ux * 10f + px * 5f, tip.y - uy * 10f + py * 5f)
    val right = Offset(tip.x - ux * 10f - px * 5f, tip.y - uy * 10f - py * 5f)
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(left.x, left.y)
        lineTo(right.x, right.y)
        close()
    }
    drawPath(path, color)
}

private fun buildPlumbText(p: PlumbProject): String {
    val sb = StringBuilder()
    sb.appendLine("پروژه: ${p.name}")
    sb.appendLine("کارفرما: ${p.client}")
    sb.appendLine("ارتفاع: ${p.heightM} m · حد: ±${String.format(Locale.US, "%.0f", p.toleranceMm())} mm")
    sb.appendLine("---")
    p.columns.forEach { c ->
        sb.appendLine(c.name)
        sb.appendLine("  گزارش افست: ${c.report.computedRefMm()} mm  لاین: ${c.report.computedLineMm()} mm")
        sb.appendLine("  کنترل افست: ${c.control.computedRefMm()} mm  لاین: ${c.control.computedLineMm()} mm")
    }
    return sb.toString()
}

private fun buildPlumbDxf(p: PlumbProject, mode: String, beforeAfter: Boolean): String {
    val sb = StringBuilder()
    fun pair(c: Int, v: String) { sb.append(c).append('\n').append(v).append('\n') }
    fun pair(c: Int, v: Double) { pair(c, String.format(Locale.US, "%.4f", v)) }
    fun pair(c: Int, v: Int) { pair(c, v.toString()) }
    fun line(layer: String, x1: Double, y1: Double, x2: Double, y2: Double, aci: Int) {
        pair(0, "LINE"); pair(8, layer); pair(62, aci)
        pair(10, x1); pair(20, y1); pair(11, x2); pair(21, y2)
    }
    fun text(layer: String, x: Double, y: Double, h: Double, s: String, aci: Int) {
        pair(0, "TEXT"); pair(8, layer); pair(62, aci)
        pair(10, x); pair(20, y); pair(40, h); pair(1, s)
    }
    /** فلش ساده: بدنه + دو بال سر */
    fun arrow(layer: String, fx: Double, fy: Double, dirX: Double, dirY: Double, len: Double, aci: Int) {
        val n = hypot(dirX, dirY).coerceAtLeast(1e-9)
        val ux = dirX / n
        val uy = dirY / n
        val tx = fx + ux * len
        val ty = fy + uy * len
        line(layer, fx, fy, tx, ty, aci)
        val hx = -uy
        val hy = ux
        val head = len * 0.28
        line(layer, tx, ty, tx - ux * head + hx * head * 0.45, ty - uy * head + hy * head * 0.45, aci)
        line(layer, tx, ty, tx - ux * head - hx * head * 0.45, ty - uy * head - hy * head * 0.45, aci)
    }
    pair(0, "SECTION"); pair(2, "HEADER"); pair(0, "ENDSEC")
    pair(0, "SECTION"); pair(2, "TABLES"); pair(0, "ENDSEC")
    pair(0, "SECTION"); pair(2, "ENTITIES")
    val longIsLet = p.longIsLetters()
    val longN = p.longCount()
    val crossN = p.crossCount()
    fun longPos(i: Int) = if (longIsLet) p.letterAxisPos(i) else p.numberAxisPos(i)
    fun crossPos(j: Int) = if (longIsLet) p.numberAxisPos(j) else p.letterAxisPos(j)
    val maxX = if (longN > 0) longPos(longN - 1) else 0.0
    val maxY = if (crossN > 0) crossPos(crossN - 1) else 0.0
    val tol = p.toleranceMm()
    // محور ۱(A)→۲(B) در مختصات نقشه (y رو به بالا)
    val (axisUx, axisUy, leftUx, leftUy) = if (p.hasAxis()) {
        val (ax, ay) = intersectionWorld(p, p.axisALetter, p.axisANumber)
        val (bx, by) = intersectionWorld(p, p.axisBLetter, p.axisBNumber)
        val dx = bx - ax
        val dy = by - ay
        val len = hypot(dx, dy).coerceAtLeast(1e-9)
        val ux = dx / len
        val uy = dy / len
        // چپِ جهت ۱→۲ در صفحهٔ نقشه (y بالا): (-uy, ux)
        arrayOf(ux, uy, -uy, ux)
    } else {
        arrayOf(0.0, 1.0, -1.0, 0.0) // پیش‌فرض: محور به بالا، چپ = غرب
    }
    val aUx = axisUx; val aUy = axisUy; val aLx = leftUx; val aLy = leftUy

    if (p.axesVisible) {
        for (i in 0 until longN) {
            val x = longPos(i)
            line("AXES", x, 0.0, x, maxY, 8)
        }
        for (j in 0 until crossN) {
            val y = crossPos(j)
            line("AXES", 0.0, y, maxX, y, 8)
        }
        if (p.hasAxis()) {
            val (ax, ay) = intersectionWorld(p, p.axisALetter, p.axisANumber)
            val (bx, by) = intersectionWorld(p, p.axisBLetter, p.axisBNumber)
            line("AXIS_REF", ax, ay, bx, by, 2) // زرد
        }
    }
    p.columns.forEach { col ->
        val (cx, cy) = columnWorld(p, col)
        val h = 0.10
        val colAci = if (col.isWallPlumb) 7 else 4
        line("COL", cx - h, cy - h, cx + h, cy - h, colAci)
        line("COL", cx + h, cy - h, cx + h, cy + h, colAci)
        line("COL", cx + h, cy + h, cx - h, cy + h, colAci)
        line("COL", cx - h, cy + h, cx - h, cy - h, colAci)
        text("COL", cx, cy, 0.10, col.name, 7)
        val reading = if (mode == "control") col.control else col.report
        fun valAci(mm: Double) = if (PlumbStore.isOutOfTol(mm, tol)) 1 else 3 // قرمز / سبز
        reading.computedRefMm()?.let { mm ->
            val aci = valAci(mm)
            text("VAL_REF", cx, cy + 0.28, 0.18, fmtMm(mm), aci)
            // افست مثبت → راست محور ۱→۲ ، منفی → چپ (برعکس قبل)
            val sign = if (mm >= 0) -1.0 else 1.0
            arrow("ARROW_REF", cx, cy + 0.12, sign * aLx, sign * aLy, 0.22, aci)
        }
        reading.computedLineMm()?.let { mm ->
            val aci = valAci(mm)
            text("VAL_LINE", cx + 0.28, cy, 0.18, fmtMm(mm), aci)
            // لاین مثبت → ۱→۲ ، منفی → ۲→۱ (برعکس قبل)
            val sign = if (mm >= 0) 1.0 else -1.0
            arrow("ARROW_LINE", cx + 0.12, cy, sign * aUx, sign * aUy, 0.22, aci)
        }
        if (beforeAfter && mode == "control") {
            col.report.computedRefMm()?.let { mm ->
                text("VAL_OLD", cx, cy + 0.48, 0.12, "(${fmtMm(mm)})", 8)
            }
            col.report.computedLineMm()?.let { mm ->
                text("VAL_OLD", cx + 0.48, cy, 0.12, "(${fmtMm(mm)})", 8)
            }
        }
    }
    pair(0, "ENDSEC"); pair(0, "EOF")
    return sb.toString()
}
