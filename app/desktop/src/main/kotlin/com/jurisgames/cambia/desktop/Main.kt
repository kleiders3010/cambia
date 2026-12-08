package com.jurisgames.cambia.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.jurisgames.cambia.core.OutFile
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.core.convert
import com.jurisgames.cambia.core.kindOf
import com.jurisgames.cambia.ui.CambiaApp
import com.jurisgames.cambia.ui.Env
import com.jurisgames.cambia.ui.Incoming
import com.jurisgames.cambia.ui.Nav
import com.jurisgames.cambia.ui.Saved
import com.jurisgames.cambia.ui.files
import com.jurisgames.cambia.ui.tr
import java.awt.FileDialog
import java.awt.Frame
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import java.nio.file.Files
import javax.swing.JFileChooser
import javax.swing.UIManager

/** A picked or dropped file as the converter sees it (what it is comes from its bytes, not its name). */
fun srcOf(f: File): Src? = runCatching { Src(f.name, f.length(), f.inputStream().use { kindOf(it) }, f) }.getOrNull()

/** Dropped or pasted files: a folder adds the files right inside it (one level); what can't be opened is counted,
 *  never silently dropped (UX review U-C7). */
fun offerFiles(list: List<File>) {
    val all = list.flatMap { if (it.isDirectory) it.listFiles().orEmpty().filter { f -> f.isFile }.sortedBy { f -> f.name.lowercase() } else listOf(it) }
    val srcs = all.filter { it.isFile }.mapNotNull(::srcOf)
    Incoming.offer(srcs, all.size - srcs.size)
}

/** Where a save goes first: the last folder used, else Downloads. */
private val lastDir = File(System.getProperty("user.home"), ".cambia-last-folder")

private fun startDir(): File = runCatching { File(lastDir.readText().trim()).takeIf { it.isDirectory } }.getOrNull()
    ?: File(System.getProperty("user.home"), "Downloads").takeIf { it.isDirectory } ?: File(System.getProperty("user.home"))

/** Saves into a folder the person picks; says what was saved and where (APP-RULE 280), with "Show folder" (U-C9). */
fun saveInto(dir: File, outs: List<OutFile>): Saved {
    var n = 0
    var last = ""
    for (o in outs) {
        val name = com.jurisgames.cambia.core.freeName(o.name, emptySet()) { File(dir, it).exists() }
        if (runCatching { Files.copy(o.file.toPath(), File(dir, name).toPath()) }.isSuccess) { n++; last = name }
    }
    val msg = when {
        n == 0 -> tr("Couldn't save the files there. Pick another folder.")
        n == 1 && outs.size == 1 -> tr("Saved “{name}” in {dir}", "name" to last, "dir" to dir.path)
        n == outs.size -> tr("Saved {files} in {dir}", "files" to files(n), "dir" to dir.path)
        else -> tr("Saved {files} of {all} in {dir}", "files" to files(n), "all" to outs.size, "dir" to dir.path)
    }
    return Saved(msg, n == outs.size, if (n > 0) ({ runCatching { java.awt.Desktop.getDesktop().open(dir) }; Unit }) else null, tr("Show folder"))
}

/** Copies for the clipboard live in their own folder until the next start, so a paste after the next conversion or
 *  after closing Cambia still works (U-C12). */
private val copies = File(System.getProperty("java.io.tmpdir"), "cambia-copies")

/** Copy as files: Ctrl+V pastes them into a chat, an email or a folder (APP-RULE 227). */
fun copyFiles(outs: List<OutFile>, into: File = File(copies, System.currentTimeMillis().toString())): String {
    into.mkdirs()
    val list = outs.map { o -> File(into, o.name).also { runCatching { Files.copy(o.file.toPath(), it.toPath()) } } }.filter { it.exists() }
    val t = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
        override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.javaFileListFlavor
        override fun getTransferData(f: DataFlavor): Any = list
    }
    java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(t, null)
    return if (outs.size == 1) tr("Copied “{name}”. Paste it in a chat, an email or a folder.", "name" to outs[0].name)
    else tr("Copied {files}. Paste them in a chat, an email or a folder.", "files" to files(outs.size))
}

/** A small picture for a list row (U-C1). */
fun thumbOf(codec: DesktopCodec, s: Src): ImageBitmap? = codec.thumb(s.handle as File, s.kind)?.toComposeImageBitmap()

fun main(args: Array<String>) {
    // Windows' own look for the folder chooser, not Java's "Metal" (U-C12)
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    runCatching { copies.deleteRecursively() }
    val work = Files.createTempDirectory("cambia").toFile().apply { deleteOnExit() }
    val codec = DesktopCodec()
    var frame: Frame? = null
    // files given on the command line ("Open with" in Explorer)
    offerFiles(args.map(::File))
    val env = Env(
        here = tr("this computer"),
        reads = codec.reads,
        writes = codec.writes,
        pick = {
            // on the app's own window, never behind it (U-C12)
            val d = FileDialog(frame, tr("Choose files"), FileDialog.LOAD).apply { isMultipleMode = true; isVisible = true }
            offerFiles(d.files.orEmpty().toList())
        },
        convert = { srcs, o, w, progress, stop -> convert(codec, srcs, o, File(work, "out"), w, progress, stop) },
        save = { outs, done ->
            val ch = JFileChooser(startDir()).apply {
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                dialogTitle = tr("Save in this folder")
                approveButtonText = tr("Save here")
            }
            if (ch.showDialog(frame, tr("Save here")) == JFileChooser.APPROVE_OPTION) {
                val dir = ch.selectedFile
                runCatching { lastDir.writeText(dir.path) }
                done(saveInto(dir, outs))
            } else done(null)
        },
        share = { copyFiles(it) },
        shareLabel = tr("Copy"),
        openPrivacy = { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://apps.jurisgames.com/privacy/#cambia")) } },
        openSource = { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://github.com/kleiders3010/cambia")) } },
        // an email draft in the person's email app (Cambia never goes online); no email app: the issues page
        sendFeedback = {
            val d = java.awt.Desktop.getDesktop()
            val mail = com.jurisgames.cambia.ui.Feedback.mailto(System.getProperty("jpackage.app-version") ?: "dev", System.getProperty("os.name", "?"))
            runCatching { d.mail(java.net.URI(mail)) }.onFailure { runCatching { d.browse(java.net.URI(com.jurisgames.cambia.ui.Feedback.ISSUES)) } }
        },
        thumb = { s -> thumbOf(codec, s) },
        paste = {
            @Suppress("UNCHECKED_CAST")
            val list = runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.javaFileListFlavor) as List<File> }.getOrDefault(emptyList())
            offerFiles(list)
        },
        emptyHint = tr("Choose files, or drop them here."),
        noHeicHint = tr("Use Cambia on your phone, or open the photo in the Photos app and use Save as."),
    )
    application {
        val state = rememberWindowState(width = 520.dp, height = 760.dp)
        Window(
            onCloseRequest = { work.deleteRecursively(); exitApplication() }, state = state, title = "Cambia", icon = AppIcon,
            // Ctrl+O choose, Ctrl+Enter convert, Ctrl+S save, Ctrl+V add the files on the clipboard (U-C12)
            onPreviewKeyEvent = { e ->
                if (e.type != KeyEventType.KeyDown || !e.isCtrlPressed) false
                else when (e.key) {
                    Key.O -> Nav.shortcut("open")
                    Key.Enter -> Nav.shortcut("convert")
                    Key.S -> Nav.shortcut("save")
                    Key.V -> Nav.shortcut("paste")
                    else -> false
                }
            },
        ) {
            LaunchedEffect(Unit) {
                frame = window
                // files dropped on the window join the list
                window.contentPane.dropTarget = object : DropTarget() {
                    override fun drop(e: DropTargetDropEvent) {
                        e.acceptDrop(DnDConstants.ACTION_COPY)
                        @Suppress("UNCHECKED_CAST")
                        val dropped = runCatching { e.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File> }.getOrDefault(emptyList())
                        offerFiles(dropped)
                        e.dropComplete(true)
                    }
                }
            }
            CambiaApp(env, dark = isSystemInDarkTheme())
        }
    }
}
