package com.jurisgames.cambia.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.OutFile
import com.jurisgames.cambia.core.Options
import com.jurisgames.cambia.core.Page
import com.jurisgames.cambia.core.Progress
import com.jurisgames.cambia.core.Result
import com.jurisgames.cambia.core.Size
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.core.Words
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** What a save did: the words to show, whether every file went, and a way to open them (UX review U-C9). */
class Saved(val msg: String, val all: Boolean, val open: (() -> Unit)? = null, val openLabel: String = "")

/** What the platform gives the screen. */
class Env(
    /** "this phone" / "this computer", in the person's words */
    val here: String,
    val reads: Set<Kind>,
    val writes: Set<Fmt>,
    /** Opens the platform's file picker; what is picked arrives through [Incoming] (so a picker result still lands
     *  after Android recreated the app meanwhile: UX review U-C8). */
    val pick: () -> Unit,
    /** Android's photo picker (the gallery's albums; U-C10); null where there is none. */
    val pickPhotos: (() -> Unit)? = null,
    /** Runs the conversion (off the main thread). */
    val convert: (List<Src>, Options, Words, progress: (Progress) -> Unit, stop: () -> Boolean) -> Result,
    /** Saves the files where the platform keeps downloads, or where the person picks; null when the person cancelled. */
    val save: (List<OutFile>, onDone: (Saved?) -> Unit) -> Unit,
    /** Hands the files to another app (Android share sheet; desktop: the clipboard, as files); a message to show, or null. */
    val share: ((List<OutFile>) -> String?)?,
    val shareLabel: String = tr("Share"),
    /** Opens our privacy page in the browser (the app itself has no network). */
    val openPrivacy: (() -> Unit)? = null,
    /** "Send feedback": an email draft to hello@jurisgames.com (the app has no network; [Feedback]). */
    val sendFeedback: (() -> Unit)? = null,
    /** Opens the source code page in the browser (U-C18). */
    val openSource: (() -> Unit)? = null,
    /** A small picture of a file for its row (called off the main thread); null = the file's icon (U-C1). */
    val thumb: ((Src) -> ImageBitmap?)? = null,
    /** Results of the last conversion still kept from before the app was closed (Android; U-C8). */
    val lastResults: () -> List<OutFile> = { emptyList() },
    /** The person is done with the results: the kept copies can go. */
    val discard: () -> Unit = {},
    /** Desktop Ctrl+V: files on the clipboard join the list (through [Incoming]). */
    val paste: (() -> Unit)? = null,
    /** Android 9: forget the remembered save folder, so the next Save asks again. */
    val changeFolder: (() -> Unit)? = null,
    /** One grey line on the empty screen: the other ways in, and where saved files go (U-C20). */
    val emptyHint: String = "",
    /** After "HEIC files can't be opened on this computer": what to do instead (U-C2). */
    val noHeicHint: String? = null,
)

/** Files handed to the app from outside (share sheet, Open with, drag and drop, a picker). */
object Incoming {
    var srcs by mutableStateOf<List<Src>>(emptyList())
        private set

    /** Files that arrived but could not be opened (no name or stream; a folder): said, never silently dropped (U-C7). */
    var failed by mutableStateOf(0)
        private set
    var serial by mutableStateOf(0)
        private set

    fun offer(list: List<Src>, failed: Int = 0) {
        if (list.isEmpty() && failed == 0) return
        srcs = srcs + list
        this.failed += failed
        serial++
    }

    fun take(): Pair<List<Src>, Int> = (srcs to failed).also { srcs = emptyList(); failed = 0 }
}

/** Android's Back, asked by the activity before it leaves. True = the screen stepped back itself (results -> the
 *  list); false = the activity goes to the background, never finishing, so nothing is lost (U-C3). Desktop keys come
 *  here too ("open", "convert", "save", "paste"; U-C12). */
object Nav {
    var back: () -> Boolean = { false }
    var shortcut: (String) -> Boolean = { false }
}

/** What the screen holds. Android keeps one for the whole process, so a recreated activity finds its list and its
 *  results again; the activity also writes the list's files into its saved state (U-C8). */
class Session {
    val picked = mutableStateListOf<Src>()
    /** Files that arrived while results were waiting to be saved or while converting: the next conversion's (U-C7). */
    val waiting = mutableStateListOf<Src>()
    var options by mutableStateOf(Options())
    var result by mutableStateOf<Result?>(null)
    var saved by mutableStateOf<Saved?>(null)
}

fun words(env: Env) = Words(
    manyName = tr("Pictures {date}", "date" to LocalDate.now()),
    pageName = { name, n -> tr("{name} page {n}", "name" to name, "n" to n) },
    unreadable = tr("This file seems damaged: it couldn't be read."),
    unknown = tr("Cambia can't convert this kind of file."),
    cantOpenHere = { k -> cantOpen(env, k) },
    locked = tr("This PDF has a password. Open it in a PDF app, save a copy without the password, and try that one."),
    alreadyPdf = tr("Already a PDF, so it isn't in the new PDF."),
    tooBig = tr("Too big to convert at this size. Try a smaller size."),
    tooBigHere = tr("Too big to convert on {here}, even at the smallest size.", "here" to env.here),
    shrunk = tr("Made smaller than you asked, so it fits in memory."),
    partPdf = { n, all -> tr("Has {n} of {all} pictures: you stopped.", "n" to n, "all" to all) },
    partPages = { n, all -> if (all > 0) tr("{n} of {all} pages made: you stopped.", "n" to n, "all" to all) else tr("{n} pages made: you stopped.", "n" to n) },
)

fun cantOpen(env: Env, k: Kind): String {
    val hint = env.noHeicHint?.takeIf { k == Kind.HEIC || k == Kind.AVIF }
    val s = tr("{kind} files can't be opened on {here}.", "kind" to k.label, "here" to env.here)
    return if (hint == null) s else "$s $hint"
}

private val Green = Color(0xFF2F6F8F)

@Composable
fun CambiaTheme(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dark) darkColorScheme(primary = Color(0xFF8CC8E6), secondaryContainer = Color(0xFF244A5C))
    else lightColorScheme(primary = Green, secondaryContainer = Color(0xFFD6E9F3))
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CambiaApp(env: Env, dark: Boolean = false, session: Session = remember { Session() }) = CambiaTheme(dark) {
    val picked = session.picked
    var options by session::options
    var result by session::result
    var saved by session::saved
    var running by remember { mutableStateOf<Progress?>(null) }
    var stopAsked by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var about by remember { mutableStateOf(false) }
    val last = remember { env.lastResults() }
    val scope = rememberCoroutineScope()

    fun addAll(list: List<Src>) {
        val seen = picked.map { it.name to it.bytes }.toSet()
        picked += list.filter { (it.name to it.bytes) !in seen }.distinctBy { it.name to it.bytes }
    }

    fun toList() {
        // back from results: the list as it was, plus whatever arrived meanwhile
        result = null; saved = null
        addAll(session.waiting.toList()); session.waiting.clear()
    }

    LaunchedEffect(Incoming.serial) {
        val (list, failed) = Incoming.take()
        val msgs = mutableListOf<String>()
        if (list.isNotEmpty()) {
            val r = result
            val keep = running != null || (r != null && r.files.isNotEmpty() && saved?.all != true)
            if (keep) {
                // unsaved results or a conversion on screen: never wiped by a file that arrives (U-C7)
                session.waiting += list
                msgs += tr("{files} added for the next conversion.", "files" to files(list.size))
            } else {
                if (r != null) { result = null; saved = null }
                addAll(list)
            }
        }
        if (failed > 0) msgs += if (failed == 1) tr("1 file couldn't be opened.") else tr("{n} files couldn't be opened.", "n" to failed)
        if (msgs.isNotEmpty()) notice = msgs.joinToString(" ")
    }

    val pictures = picked.count { it.kind != Kind.PDF }
    val pdfs = picked.count { it.kind == Kind.PDF }
    val choices = env.writes.filter { it != Fmt.PDF || pictures > 0 }
    // the chosen format always one of the chips: removing the last picture with PDF chosen left none chosen (U-C11)
    LaunchedEffect(choices) { if (picked.isNotEmpty() && options.to !in choices) options = options.copy(to = choices.firstOrNull() ?: Fmt.JPG) }
    val ordered = options.to == Fmt.PDF && options.onePdf && pictures > 1
    val count = if (options.to == Fmt.PDF) pictures else picked.size

    fun start() {
        if (count == 0) return
        val srcs = picked.toList()
        val o = options
        val w = words(env)
        stopAsked = false
        running = Progress(1, if (o.to == Fmt.PDF) srcs.count { it.kind != Kind.PDF } else srcs.size)
        scope.launch {
            val r = withContext(Dispatchers.Default) {
                runCatching { env.convert(srcs, o, w, { p -> running = p }, { stopAsked }) }
            }
            running = null
            r.onSuccess { result = it; saved = null }.onFailure { notice = tr("Something went wrong while converting. Nothing was changed; try again.") }
        }
    }

    fun doSave() {
        val r = result ?: return
        if (r.files.isEmpty() || saved?.all == true) return
        env.save(r.files) { s -> if (s != null) { saved = s; notice = null } }
    }

    fun more(rest: List<Src>?) {
        picked.clear()
        rest?.let { addAll(it) }
        addAll(session.waiting.toList()); session.waiting.clear()
        result = null; saved = null
        env.discard()
    }

    SideEffect {
        Nav.back = {
            when {
                running != null -> false // converting goes on in the background
                result != null -> { toList(); true }
                else -> false
            }
        }
        Nav.shortcut = { k ->
            when (k) {
                "open" -> { if (running == null && result == null) env.pick(); true }
                "convert" -> { if (running == null && result == null && picked.isNotEmpty()) start(); true }
                "save" -> { if (result != null) doSave(); true }
                "paste" -> env.paste?.let { it(); true } ?: false
                else -> false
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // top bar: back (on results), title, menu
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (result != null) IconButton(onClick = { toList() }, modifier = Modifier.testTag("back")) { Icon(Ic.Back, tr("Back")) }
                else Spacer(Modifier.size(12.dp))
                Text(if (result != null) tr("Done") else "Cambia", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.testTag("menu")) { Icon(Ic.More, tr("More")) }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(tr("Why your files stay here")) }, onClick = { menu = false; about = true }, modifier = Modifier.testTag("about"))
                        if (result == null && running == null && picked.size > 1) DropdownMenuItem(text = { Text(tr("Sort by name")) }, onClick = {
                            menu = false
                            val sorted = picked.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }); picked.clear(); picked += sorted
                        }, modifier = Modifier.testTag("sort"))
                        if (picked.isNotEmpty() && running == null) DropdownMenuItem(text = { Text(tr("Clear the list")) }, onClick = { menu = false; more(null) }, modifier = Modifier.testTag("clear"))
                        env.changeFolder?.let { change -> DropdownMenuItem(text = { Text(tr("Change the save folder")) }, onClick = { menu = false; change() }) }
                        // in the main menu itself (Kleider, 2026-11-21: "Make sure users always have an easy way to give feedback or report bugs on ALL our apps")
                        env.sendFeedback?.let { send -> DropdownMenuItem(text = { Text(tr("Send feedback")) }, onClick = { menu = false; send() }, modifier = Modifier.testTag("feedbackMenu")) }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val r = result
                when {
                    running != null -> Running(running!!, stopAsked) { stopAsked = true }
                    r != null -> Results(r, env, saved, onSave = ::doSave, onShare = { f -> env.share?.invoke(f)?.let { notice = it } }, onRest = { more(r.notDone) }, onMore = { more(null) })
                    picked.isEmpty() -> Empty(env, last) { result = Result(last, emptyList()) }
                    else -> LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(files(picked.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).testTag("count"))
                                env.pickPhotos?.let { photos -> TextButton(onClick = photos, modifier = Modifier.testTag("addPhotos").semantics { contentDescription = tr("Add photos") }) { Icon(Ic.Add, null); Spacer(Modifier.size(4.dp)); Text(tr("Photos")) } }
                                TextButton(onClick = env.pick, modifier = Modifier.testTag("addMore").semantics { contentDescription = tr("Add files") }) {
                                    Icon(Ic.Add, null); Spacer(Modifier.size(4.dp)); Text(if (env.pickPhotos != null) tr("Files") else tr("Add files"))
                                }
                            }
                            if (ordered) Text(tr("The PDF's pages go in this order. Move them with the arrows."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("orderHint"))
                        }
                        itemsIndexed(picked, key = { _, s -> s.name + s.bytes }) { i, s ->
                            FileRow(s, env, if (ordered && s.kind != Kind.PDF) i else -1, picked.size, onMove = { d ->
                                val j = i + d
                                if (j in picked.indices) picked.add(j, picked.removeAt(i))
                            }) { picked.remove(s) }
                        }
                        item {
                            Spacer(Modifier.height(16.dp))
                            Text(tr("Convert to"), style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (f in choices) FilterChip(options.to == f, onClick = { options = options.copy(to = f) }, label = { Text(f.label) }, modifier = Modifier.testTag("to-${f.ext}"))
                            }
                            // JPGs to JPG: say what it does, as it may not look like anything (U-C17)
                            if (options.to != Fmt.PDF && picked.all { it.kind.name == options.to.name }) {
                                Text(tr("Already {fmt}: Cambia leaves out location details, and makes them smaller if you pick a size.", "fmt" to options.to.label), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp).testTag("sameFormat"))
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
                HorizontalDivider()
                Button(onClick = ::start, enabled = count > 0, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp).testTag("convert")) {
                    Text(convertLabel(options, pictures, picked.size))
                }
            }
            notice?.let { msg ->
                LaunchedEffect(msg) { kotlinx.coroutines.delay((5000 + msg.length * 70L).coerceAtMost(10_000)); if (notice == msg) notice = null }
                Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(12.dp).testTag("notice").semantics { liveRegion = LiveRegionMode.Polite }) {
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
        title = { Text(tr("Why your files stay here")) },
        text = {
            Column {
                Text(tr("Online converter websites see every file you upload, and some send back files with malware. Cambia converts on {here} instead. On Android it has no internet permission at all, so it can't send your files anywhere: you can check that in the app's permissions. No account, no ads, nothing is collected.", "here" to env.here))
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    env.openPrivacy?.let { open -> TextButton(onClick = { about = false; open() }) { Text(tr("Privacy policy")) } }
                    env.openSource?.let { open -> TextButton(onClick = { about = false; open() }, modifier = Modifier.testTag("source")) { Text(tr("Source code")) } }
                }
            }
        },
        modifier = Modifier.testTag("aboutDialog"),
    )
}

/** The button's words; never a count of 0 (U-C11). */
fun convertLabel(o: Options, pictures: Int, total: Int): String = when {
    o.to == Fmt.PDF && o.onePdf && pictures > 1 -> tr("Make one PDF of {n} pictures", "n" to pictures)
    o.to == Fmt.PDF -> if (pictures <= 1) tr("Make a PDF") else tr("Make {n} PDFs", "n" to pictures)
    total == 1 -> tr("Convert to {fmt}", "fmt" to o.to.label)
    else -> tr("Convert {files} to {fmt}", "files" to files(total), "fmt" to o.to.label)
}

/** The empty screen's promise, true for this device: no "HEIC to JPG" where HEIC can't be read (U-C2). */
fun emptyLine(env: Env): String =
    if (Kind.HEIC in env.reads) tr("HEIC to JPG, pictures to one PDF, PDF pages to pictures, smaller photos. Nothing is uploaded.")
    else tr("Pictures to one PDF, PDF pages to pictures, JPG, PNG and WebP, smaller photos. Nothing is uploaded.")

@Composable
private fun Empty(env: Env, last: List<OutFile>, onLast: () -> Unit) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
            Icon(Ic.Image, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(20.dp))
        Text(tr("Convert photos and PDFs on {here}", "here" to env.here), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text(emptyLine(env), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("emptyLine"))
        Spacer(Modifier.height(24.dp))
        val photos = env.pickPhotos
        if (photos != null) {
            Button(onClick = photos, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pickPhotos")) { Text(tr("Choose photos")) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = env.pick, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pick")) { Text(tr("Choose files")) }
            Spacer(Modifier.height(6.dp))
            Text(tr("In Files, press and hold to pick several."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Button(onClick = env.pick, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pick")) { Text(tr("Choose files")) }
        Spacer(Modifier.height(12.dp))
        val kinds = listOf(Kind.HEIC, Kind.JPG, Kind.PNG, Kind.WEBP, Kind.GIF, Kind.BMP, Kind.AVIF, Kind.TIFF, Kind.PDF).filter { it in env.reads }
        Text(kinds.joinToString(", ") { it.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (env.emptyHint.isNotEmpty()) Text(env.emptyHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp).testTag("emptyHint"))
        if (last.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onLast, modifier = Modifier.testTag("last")) { Text(tr("Show your last converted files ({n})", "n" to last.size)) }
        }
    }
}

/** One file of the list: its picture, name and kind; [index] >= 0 adds up/down arrows (the order of one PDF; U-C1). */
@Composable
private fun FileRow(s: Src, env: Env, index: Int, size: Int, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("file-${s.name}"), verticalAlignment = Alignment.CenterVertically) {
        val thumb by produceState<ImageBitmap?>(null, s) {
            val t = env.thumb
            if (t != null && s.kind in env.reads) value = withContext(Dispatchers.IO) { runCatching { t(s) }.getOrNull() }
        }
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            val b = thumb
            if (b != null) Image(b, null, Modifier.size(48.dp), contentScale = ContentScale.Crop)
            else Icon(if (s.kind == Kind.PDF) Ic.Pdf else Ic.Image, null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val can = s.kind in env.reads
            Text(
                if (can) "${s.kind.label} · ${bytes(s.bytes)}" else if (s.kind == Kind.OTHER) tr("Cambia can't convert this kind of file: it will be left out") else cantOpen(env, s.kind),
                style = MaterialTheme.typography.bodySmall,
                color = if (can) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        if (index >= 0) {
            IconButton(onClick = { onMove(-1) }, enabled = index > 0, modifier = Modifier.testTag("up-${s.name}")) { Icon(Ic.Up, tr("Move {name} up", "name" to s.name)) }
            IconButton(onClick = { onMove(1) }, enabled = index < size - 1, modifier = Modifier.testTag("down-${s.name}")) { Icon(Ic.Down, tr("Move {name} down", "name" to s.name)) }
        }
        IconButton(onClick = onRemove, modifier = Modifier.testTag("remove-${s.name}")) { Icon(Ic.Close, tr("Remove {name}", "name" to s.name)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionsBlock(o: Options, pictures: Int, pdfs: Int, set: (Options) -> Unit) {
    if (o.to == Fmt.PDF && pictures > 1) {
        // the whole row toggles, and TalkBack reads it as one switch (U-C14)
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).toggleable(value = o.onePdf, role = Role.Switch, onValueChange = { set(o.copy(onePdf = it)) }).testTag("onePdfRow"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(tr("All pictures in one PDF"), modifier = Modifier.weight(1f))
            Switch(o.onePdf, null, modifier = Modifier.testTag("onePdf"))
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
        val label = tr("Quality")
        val state = qualityLabel(o.quality)
        Slider(o.quality.toFloat(), { set(o.copy(quality = it.toInt())) }, valueRange = 50f..100f, steps = 9, modifier = Modifier.testTag("quality").semantics { contentDescription = label; stateDescription = state })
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

/** "Page 37 of 120" inside a PDF, else "Converting 2 of 5…" (U-C4). */
fun runningText(p: Progress): List<String> = if (p.pages > 1) listOfNotNull(
    tr("Page {page} of {pages}", "page" to p.page.coerceIn(1, p.pages), "pages" to p.pages),
    if (p.files > 1) tr("File {file} of {files}", "file" to p.file, "files" to p.files) else null,
) else listOf(tr("Converting {done} of {total}…", "done" to p.file.coerceIn(1, maxOf(1, p.files)), "total" to p.files))

@Composable
private fun Running(p: Progress, stopping: Boolean, onStop: () -> Unit) {
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(48.dp))
        val lines = runningText(p)
        Text(lines[0], style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("running"))
        lines.drop(1).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onStop, enabled = !stopping) { Text(if (stopping) tr("Stopping…") else tr("Stop")) }
    }
}

@Composable
private fun Results(r: Result, env: Env, saved: Saved?, onSave: () -> Unit, onShare: (List<OutFile>) -> Unit, onRest: () -> Unit, onMore: () -> Unit) {
    Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                Text(
                    if (r.files.isEmpty()) tr("Nothing was converted.") else if (r.files.size == 1) tr("1 file ready, {size}.", "size" to bytes(r.files.single().file.length())) else tr("{n} files ready, {size} in all.", "n" to r.files.size, "size" to bytes(r.files.sumOf { it.file.length() })),
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp).testTag("resultInfo"),
                )
                // where the saved files are, for good, with a way to open them (U-C9)
                if (saved != null) Row(Modifier.fillMaxWidth().testTag("savedInfo"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(8.dp))
                    Text(saved.msg, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    saved.open?.let { open -> TextButton(onClick = open, modifier = Modifier.testTag("open")) { Text(saved.openLabel) } }
                }
            }
            items(r.files, key = { it.name }) { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("out-${f.name}"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (f.mime == Fmt.PDF.mime) Ic.Pdf else Ic.Image, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(12.dp))
                    Text(f.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(bytes(f.file.length()), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (r.stopped || r.notes.isNotEmpty()) item {
                Spacer(Modifier.height(12.dp))
                if (r.stopped) Text(
                    if (r.notDone.isEmpty()) tr("You stopped the conversion.") else tr("You stopped: {files} not converted.", "files" to files(r.notDone.size)),
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("stopped"),
                )
            }
            items(r.notes) { p -> Note(p.name, p.why, MaterialTheme.colorScheme.onSurfaceVariant, "note-${p.name}") }
            if (r.problems.isNotEmpty()) item {
                Spacer(Modifier.height(12.dp))
                Text(if (r.problems.size == 1) tr("1 file was not converted") else tr("{n} files were not converted", "n" to r.problems.size), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            }
            items(r.problems) { p -> Note(p.name, p.why, MaterialTheme.colorScheme.error, "problem-${p.name}") }
            // left out on purpose, as the list said before: grey, not red (U-C19)
            if (r.leftOut.isNotEmpty()) item {
                Spacer(Modifier.height(12.dp))
                Text(tr("Left out"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(r.leftOut) { p -> Note(p.name, p.why, MaterialTheme.colorScheme.onSurfaceVariant, "left-${p.name}") }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (r.files.isNotEmpty()) {
                val done = saved?.all == true
                Button(onClick = onSave, enabled = !done, modifier = Modifier.weight(1f).height(52.dp).testTag("save")) {
                    Icon(if (done) Ic.Check else Ic.Save, null); Spacer(Modifier.size(8.dp)); Text(if (done) tr("Saved") else tr("Save"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (env.share != null) {
                    OutlinedButton(onClick = { onShare(r.files) }, modifier = Modifier.weight(1f).height(52.dp).testTag("share")) {
                        Icon(Ic.Share, null); Spacer(Modifier.size(8.dp)); Text(env.shareLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp)) {
            if (r.notDone.isNotEmpty()) TextButton(onClick = onRest, modifier = Modifier.testTag("rest")) { Text(tr("Convert the rest")) }
            TextButton(onClick = onMore, modifier = Modifier.testTag("more")) { Text(tr("Convert other files")) }
        }
    }
}

@Composable
private fun Note(name: String, why: String, color: Color, tag: String) {
    Column(Modifier.padding(vertical = 4.dp).testTag(tag)) {
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(why, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
