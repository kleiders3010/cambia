package com.jurisgames.cambia.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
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

/** A picked or dropped file as the converter sees it (what it is comes from its bytes, not its name). */
fun srcOf(f: File): Src? = runCatching { Src(f.name, f.length(), f.inputStream().use { kindOf(it) }, f) }.getOrNull()

/** Where a save goes first: the last folder used, else Downloads. */
private val lastDir = File(System.getProperty("user.home"), ".cambia-last-folder")

private fun startDir(): File = runCatching { File(lastDir.readText().trim()).takeIf { it.isDirectory } }.getOrNull()
    ?: File(System.getProperty("user.home"), "Downloads").takeIf { it.isDirectory } ?: File(System.getProperty("user.home"))

/** Saves into a folder the person picks; says what was saved and where (APP-RULE 280). */
fun saveInto(dir: File, outs: List<OutFile>): String {
    var n = 0
    var last = ""
    for (o in outs) {
        val name = com.jurisgames.cambia.core.freeName(o.name, emptySet()) { File(dir, it).exists() }
        if (runCatching { Files.copy(o.file.toPath(), File(dir, name).toPath()) }.isSuccess) { n++; last = name }
    }
    return when {
        n == 0 -> tr("Couldn't save the files there. Pick another folder.")
        n == 1 && outs.size == 1 -> tr("Saved “{name}” in {dir}", "name" to last, "dir" to dir.path)
        n == outs.size -> tr("Saved {files} in {dir}", "files" to files(n), "dir" to dir.path)
        else -> tr("Saved {files} of {all} in {dir}", "files" to files(n), "all" to outs.size, "dir" to dir.path)
    }
}

/** Copy as files: Ctrl+V pastes them into a chat, an email or a folder (APP-RULE 227). */
fun copyFiles(outs: List<OutFile>): String {
    val list = outs.map { it.file }
    val t = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
        override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.javaFileListFlavor
        override fun getTransferData(f: DataFlavor): Any = list
    }
    java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(t, null)
    return if (outs.size == 1) tr("Copied “{name}”. Paste it in a chat, an email or a folder.", "name" to outs[0].name)
    else tr("Copied {files}. Paste them in a chat, an email or a folder.", "files" to files(outs.size))
}

fun main(args: Array<String>) {
    val work = Files.createTempDirectory("cambia").toFile().apply { deleteOnExit() }
    val codec = DesktopCodec()
    // files given on the command line ("Open with" in Explorer)
    Incoming.srcs = args.map(::File).filter { it.isFile }.mapNotNull(::srcOf)
    val env = Env(
        here = tr("this computer"),
        reads = codec.reads,
        writes = codec.writes,
        pick = { done ->
            val d = FileDialog(null as Frame?, tr("Choose files"), FileDialog.LOAD).apply { isMultipleMode = true; isVisible = true }
            done(d.files.orEmpty().toList().mapNotNull(::srcOf))
        },
        convert = { srcs, o, w, progress, stop -> convert(codec, srcs, o, File(work, "out"), w, progress, stop) },
        save = { outs, done ->
            val ch = JFileChooser(startDir()).apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; dialogTitle = tr("Save in this folder") }
            if (ch.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                val dir = ch.selectedFile
                runCatching { lastDir.writeText(dir.path) }
                done(saveInto(dir, outs))
            } else done(null)
        },
        share = ::copyFiles,
        shareLabel = tr("Copy"),
        openPrivacy = { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://apps.jurisgames.com/privacy/#cambia")) } },
    )
    application {
        val state = rememberWindowState(width = 520.dp, height = 760.dp)
        Window(onCloseRequest = { work.deleteRecursively(); exitApplication() }, state = state, title = "Cambia", icon = AppIcon) {
            // files dropped on the window join the list
            LaunchedEffect(Unit) {
                window.contentPane.dropTarget = object : DropTarget() {
                    override fun drop(e: DropTargetDropEvent) {
                        e.acceptDrop(DnDConstants.ACTION_COPY)
                        @Suppress("UNCHECKED_CAST")
                        val dropped = runCatching { e.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File> }.getOrDefault(emptyList())
                        Incoming.srcs = dropped.filter { it.isFile }.mapNotNull(::srcOf)
                        e.dropComplete(true)
                    }
                }
            }
            CambiaApp(env, dark = isSystemInDarkTheme())
        }
    }
}
