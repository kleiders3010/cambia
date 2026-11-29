package com.jurisgames.cambia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.OutFile
import com.jurisgames.cambia.core.Options
import com.jurisgames.cambia.core.Page
import com.jurisgames.cambia.core.Result
import com.jurisgames.cambia.core.Size
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.core.Words
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** What the platform gives the screen. */
class Env(
    /** "this phone" / "this computer", in the person's words */
    val here: String,
    val reads: Set<Kind>,
    val writes: Set<Fmt>,
    /** Opens the platform's picker; the picked files come back (possibly none). */
    val pick: (onPicked: (List<Src>) -> Unit) -> Unit,
    /** Runs the conversion (off the main thread). */
    val convert: (List<Src>, Options, Words, progress: (Int, Int) -> Unit, stop: () -> Boolean) -> Result,
    /** Saves the files where the platform keeps downloads, or where the person picks; says what happened
     *  ("Saved “x.jpg” in Downloads/Cambia"), or null when the person cancelled. */
    val save: (List<OutFile>, onDone: (String?) -> Unit) -> Unit,
    /** Hands the files to another app (Android share sheet; desktop: the clipboard, as files); a message to show, or null. */
    val share: ((List<OutFile>) -> String?)?,
    val shareLabel: String = tr("Share"),
    /** Opens our privacy page in the browser (the app itself has no network). */
    val openPrivacy: (() -> Unit)? = null,
)

/** Files handed to the app from outside (share sheet, Open with, drag and drop). */
object Incoming {
    var srcs by mutableStateOf<List<Src>>(emptyList())
}

fun words() = Words(
    manyName = tr("Pictures {date}", "date" to LocalDate.now()),
    pageName = { name, n -> tr("{name} page {n}", "name" to name, "n" to n) },
    unreadable = tr("This file is damaged or isn't a picture or PDF."),
    cantOpenHere = { k -> tr("{kind} files can't be opened on this device.", "kind" to k.label) },
    locked = tr("This PDF has a password. Open it in a PDF app, save a copy without the password, and try that one."),
    alreadyPdf = tr("Already a PDF: left out of the new PDF."),
    tooBig = tr("Too big to convert on this device. Try a smaller size."),
)

private val Green = Color(0xFF2F6F8F)

@Composable
fun CambiaTheme(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dark) darkColorScheme(primary = Color(0xFF8CC8E6), secondaryContainer = Color(0xFF244A5C))
    else lightColorScheme(primary = Green, secondaryContainer = Color(0xFFD6E9F3))
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CambiaApp(env: Env, dark: Boolean = false) = CambiaTheme(dark) {
    val picked = remember { mutableStateListOf<Src>() }
    var options by remember { mutableStateOf(Options()) }
    var running by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var stopAsked by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Result?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var about by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun add(list: List<Src>) {
        val seen = picked.map { it.name to it.bytes }.toSet()
        picked += list.filter { (it.name to it.bytes) !in seen }
        result = null
        // a sensible first choice: HEIC/WebP/PNG photos usually go to JPG; JPGs to PDF when there are several
        if (picked.isNotEmpty() && picked.all { it.kind == Kind.PDF }) options = options.copy(to = Fmt.JPG)
    }
    if (Incoming.srcs.isNotEmpty()) LaunchedEffect(Incoming.srcs) { add(Incoming.srcs); Incoming.srcs = emptyList() }

    val pictures = picked.count { it.kind != Kind.PDF }
    val pdfs = picked.count { it.kind == Kind.PDF }
    val choices = env.writes.filter { it != Fmt.PDF || pictures > 0 }

    fun start() {
        val srcs = picked.toList()
        val o = options
        val w = words()
        stopAsked = false
        running = 0 to srcs.size
        scope.launch {
            val r = withContext(Dispatchers.Default) {
                runCatching { env.convert(srcs, o, w, { d, t -> running = d to t }, { stopAsked }) }
            }
            running = null
            r.onSuccess { result = it }.onFailure { notice = tr("Something went wrong while converting. Nothing was changed; try again.") }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // top bar: back (on results), title, menu
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (result != null) IconButton(onClick = { result = null }, modifier = Modifier.testTag("back")) { Icon(Ic.Back, tr("Back")) }
                else Spacer(Modifier.size(12.dp))
                Text(if (result != null) tr("Converted") else "Cambia", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.testTag("menu")) { Icon(Ic.More, tr("More")) }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(tr("Why your files stay here")) }, onClick = { menu = false; about = true }, modifier = Modifier.testTag("about"))
                        if (picked.isNotEmpty()) DropdownMenuItem(text = { Text(tr("Clear the list")) }, onClick = { menu = false; picked.clear(); result = null }, modifier = Modifier.testTag("clear"))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val r = result
                when {
                    running != null -> Running(running!!, stopAsked) { stopAsked = true }
                    r != null -> Results(r, env, onSaved = { notice = it }, onMore = { picked.clear(); result = null })
                    picked.isEmpty() -> Empty(env) { env.pick { add(it) } }
                    else -> LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(files(picked.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).testTag("count"))
                                TextButton(onClick = { env.pick { add(it) } }, modifier = Modifier.testTag("addMore")) { Icon(Ic.Add, null); Spacer(Modifier.size(6.dp)); Text(tr("Add files")) }
                            }
                        }
                        items(picked, key = { it.name + it.bytes }) { s -> FileRow(s, env) { picked.remove(s) } }
                        item {
                            Spacer(Modifier.height(16.dp))
                            Text(tr("Convert to"), style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (f in choices) FilterChip(options.to == f, onClick = { options = options.copy(to = f) }, label = { Text(f.label) }, modifier = Modifier.testTag("to-${f.ext}"))
                            }
                            OptionsBlock(options, pictures, pdfs) { options = it }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Ic.Lock, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.size(8.dp))
                                Text(tr("Converted on {here}. Location, camera and date details are left out of the new files.", "here" to env.here), style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }
            if (running == null && result == null && picked.isNotEmpty()) {
                val n = if (options.to == Fmt.PDF) pictures else picked.size
                HorizontalDivider()
                Button(onClick = ::start, enabled = n > 0, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp).testTag("convert")) {
                    Text(convertLabel(options, pictures, picked.size))
                }
            }
            notice?.let { msg ->
                LaunchedEffect(msg) { kotlinx.coroutines.delay((5000 + msg.length * 70L).coerceAtMost(10_000)); if (notice == msg) notice = null }
                Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("notice")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(msg, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.weight(1f).padding(14.dp))
                        TextButton(onClick = { notice = null }) { Text(tr("OK"), color = MaterialTheme.colorScheme.inversePrimary) }
                    }
                }
            }
        }
    }
    if (about) AlertDialog(
        onDismissRequest = { about = false },
        confirmButton = { TextButton(onClick = { about = false }) { Text(tr("OK")) } },
        dismissButton = env.openPrivacy?.let { open -> { TextButton(onClick = { about = false; open() }) { Text(tr("Privacy policy")) } } },
        title = { Text(tr("Why your files stay here")) },
        text = {
            Text(tr("Online converter websites see every file you upload, and some send back files with malware. Cambia converts on {here} instead. On Android it has no internet permission at all, so it can't send your files anywhere: you can check that in the app's permissions. No account, no ads, nothing is collected.", "here" to env.here))
        },
        modifier = Modifier.testTag("aboutDialog"),
    )
}

fun convertLabel(o: Options, pictures: Int, total: Int): String = when {
    o.to == Fmt.PDF && o.onePdf && pictures > 1 -> tr("Make one PDF of {n} pictures", "n" to pictures)
    o.to == Fmt.PDF -> if (pictures == 1) tr("Make a PDF") else tr("Make {n} PDFs", "n" to pictures)
    total == 1 -> tr("Convert to {fmt}", "fmt" to o.to.label)
    else -> tr("Convert {files} to {fmt}", "files" to files(total), "fmt" to o.to.label)
}

@Composable
private fun Empty(env: Env, onPick: () -> Unit) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
            Icon(Ic.Image, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(20.dp))
        Text(tr("Convert photos and PDFs on {here}", "here" to env.here), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(tr("HEIC to JPG, pictures to one PDF, PDF pages to pictures, smaller photos. Nothing is uploaded."), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onPick, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pick")) { Text(tr("Choose files")) }
        Spacer(Modifier.height(12.dp))
        val kinds = listOf(Kind.HEIC, Kind.JPG, Kind.PNG, Kind.WEBP, Kind.GIF, Kind.BMP, Kind.AVIF, Kind.PDF).filter { it in env.reads }
        Text(kinds.joinToString(", ") { it.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FileRow(s: Src, env: Env, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("file-${s.name}"), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (s.kind == Kind.PDF) Ic.Pdf else Ic.Image, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val can = s.kind in env.reads
            Text(
                if (can) "${s.kind.label} · ${bytes(s.bytes)}" else if (s.kind == Kind.OTHER) tr("Not a picture or PDF: it will be left out") else tr("{kind}: can't be opened on this device", "kind" to s.kind.label),
                style = MaterialTheme.typography.bodySmall,
                color = if (can) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.testTag("remove-${s.name}")) { Icon(Ic.Close, tr("Remove {name}", "name" to s.name)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionsBlock(o: Options, pictures: Int, pdfs: Int, set: (Options) -> Unit) {
    if (o.to == Fmt.PDF && pictures > 1) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("All pictures in one PDF"), modifier = Modifier.weight(1f))
            Switch(o.onePdf, { set(o.copy(onePdf = it)) }, modifier = Modifier.testTag("onePdf"))
        }
    }
    if (o.to == Fmt.PDF) {
        Text(tr("Page"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in Page.entries) FilterChip(o.page == p, onClick = { set(o.copy(page = p)) }, label = { Text(pageLabel(p)) }, modifier = Modifier.testTag("page-${p.name}"))
        }
        if (pdfs > 0) Text(tr("PDFs in the list are already PDFs: they are left out."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(tr("Size"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (z in Size.entries) FilterChip(o.size == z, onClick = { set(o.copy(size = z)) }, label = { Text(sizeLabel(z)) }, modifier = Modifier.testTag("size-${z.name}"))
    }
    if (o.to.lossy || o.to == Fmt.PDF) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Quality"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(qualityLabel(o.quality), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("qualityValue"))
        }
        Slider(o.quality.toFloat(), { set(o.copy(quality = it.toInt())) }, valueRange = 50f..100f, steps = 9, modifier = Modifier.testTag("quality"))
    }
}

fun pageLabel(p: Page) = when (p) {
    Page.FIT -> tr("Picture's shape")
    Page.A4 -> "A4"
    Page.LETTER -> tr("Letter")
}

fun sizeLabel(z: Size) = when (z) {
    Size.ORIGINAL -> tr("As it is")
    Size.LARGE -> tr("Large ({px} px)", "px" to z.px)
    Size.MEDIUM -> tr("Medium ({px} px)", "px" to z.px)
    Size.SMALL -> tr("Small ({px} px)", "px" to z.px)
}

fun qualityLabel(q: Int) = when {
    q >= 95 -> tr("{q} (best, bigger files)", "q" to q)
    q >= 80 -> tr("{q} (good)", "q" to q)
    else -> tr("{q} (smaller files)", "q" to q)
}

@Composable
private fun Running(p: Pair<Int, Int>, stopping: Boolean, onStop: () -> Unit) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(48.dp))
        Text(tr("Converting {done} of {total}…", "done" to minOf(p.first + 1, p.second), "total" to p.second), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("running"))
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { if (p.second == 0) 0f else p.first / p.second.toFloat() }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onStop, enabled = !stopping) { Text(if (stopping) tr("Stopping after this file…") else tr("Stop")) }
    }
}

@Composable
private fun Results(r: Result, env: Env, onSaved: (String) -> Unit, onMore: () -> Unit) {
    var saving by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                Text(
                    if (r.files.isEmpty()) tr("Nothing could be converted.") else if (r.files.size == 1) tr("1 file ready, {size}.", "size" to bytes(r.files.single().file.length())) else tr("{n} files ready, {size} in all.", "n" to r.files.size, "size" to bytes(r.files.sumOf { it.file.length() })),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp).testTag("resultInfo"),
                )
            }
            items(r.files, key = { it.name }) { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("out-${f.name}"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (f.mime == Fmt.PDF.mime) Ic.Pdf else Ic.Image, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(12.dp))
                    Text(f.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(bytes(f.file.length()), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (r.problems.isNotEmpty()) item {
                Spacer(Modifier.height(12.dp))
                Text(if (r.problems.size == 1) tr("1 file was not converted") else tr("{n} files were not converted", "n" to r.problems.size), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            }
            items(r.problems) { p ->
                Column(Modifier.padding(vertical = 4.dp).testTag("problem-${p.name}")) {
                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(p.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (r.files.isNotEmpty()) {
                Button(onClick = { saving = true; env.save(r.files) { msg -> saving = false; msg?.let(onSaved) } }, enabled = !saving, modifier = Modifier.weight(1f).height(52.dp).testTag("save")) {
                    Icon(Ic.Save, null); Spacer(Modifier.size(8.dp)); Text(tr("Save"))
                }
                env.share?.let { share ->
                    OutlinedButton(onClick = { share(r.files)?.let(onSaved) }, modifier = Modifier.weight(1f).height(52.dp).testTag("share")) {
                        Icon(Ic.Share, null); Spacer(Modifier.size(8.dp)); Text(env.shareLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        TextButton(onClick = onMore, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp).testTag("more")) { Text(tr("Convert other files")) }
    }
}
