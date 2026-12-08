package com.jurisgames.cambia

import android.app.DownloadManager
import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.OutFile
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.core.convert
import com.jurisgames.cambia.core.fitInside
import com.jurisgames.cambia.core.kindOf
import com.jurisgames.cambia.ui.CambiaApp
import com.jurisgames.cambia.ui.Env
import com.jurisgames.cambia.ui.Incoming
import com.jurisgames.cambia.ui.Nav
import com.jurisgames.cambia.ui.Saved
import com.jurisgames.cambia.ui.Session
import com.jurisgames.cambia.ui.files
import com.jurisgames.cambia.ui.tr
import java.io.File

class MainActivity : ComponentActivity() {
    companion object {
        /** One for the process: a recreated activity finds its list and results again (UX review U-C8). */
        val session = Session()
        private const val PICKED = "picked"
        private const val TREE = "saveTree"
    }

    private var pendingSave: Pair<List<OutFile>, (Saved?) -> Unit>? = null

    /** Results live in the app's own files, not the cache Android may empty by itself (U-C8, APP-RULE 195). */
    private val outDir by lazy { File(filesDir, "out") }

    // a picker's files always arrive through Incoming: after the activity was recreated meanwhile, too (U-C8)
    private val pick = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> offer(uris) }
    private val pickPhotos = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris -> offer(uris) }

    // Android 9 has no MediaStore Downloads for apps: the person picks a folder once; it is remembered (U-C9)
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val (outs, done) = pendingSave ?: return@registerForActivityResult
        pendingSave = null
        if (tree == null) return@registerForActivityResult done(null)
        runCatching { contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        getPreferences(MODE_PRIVATE).edit().putString(TREE, tree.toString()).apply()
        done(saveInTree(tree, outs))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Android closed the app in the background: the list comes back from the saved state (U-C8)
        if (savedInstanceState != null && session.picked.isEmpty()) {
            savedInstanceState.getStringArrayList(PICKED)?.map(Uri::parse)?.let { offer(it) }
        }
        // a share or Open with is handled once: not again when Android recreates the activity
        if (savedInstanceState == null) incoming(intent)
        val codec = AndroidCodec(contentResolver, cacheDir)
        val env = Env(
            here = tr("this phone"),
            reads = codec.reads,
            writes = codec.writes,
            pick = { pick.launch(arrayOf("image/*", "application/pdf")) },
            pickPhotos = { pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            convert = { srcs, o, w, progress, stop -> convert(codec, srcs, o, outDir, w, progress, stop) },
            save = ::save,
            share = ::share,
            openPrivacy = { browse("https://apps.jurisgames.com/privacy/#cambia") },
            openSource = { browse("https://github.com/kleiders3010/cambia") },
            sendFeedback = { sendFeedback() },
            thumb = { s -> thumb(s, codec.reads) },
            lastResults = { lastResults() },
            discard = { outDir.listFiles()?.forEach { it.delete() } },
            changeFolder = if (Build.VERSION.SDK_INT < 29) ({ getPreferences(MODE_PRIVATE).edit().remove(TREE).apply() }) else null,
            emptyHint = tr("Or share photos to Cambia from your gallery. Saved files go to Downloads/Cambia."),
        )
        // Back steps back inside the app (results -> the list) and otherwise sends it to the background, never
        // finishing it: unsaved results and a running conversion stay (U-C3)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!Nav.back()) moveTaskToBack(true)
            }
        })
        setContent { CambiaApp(env, dark = isSystemInDarkTheme(), session = session) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(PICKED, ArrayList(session.picked.mapNotNull { (it.handle as? Uri)?.toString() }))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming(intent)
    }

    /** An email draft in the person's email app (Cambia has no network); no email app: the issues page. */
    private fun sendFeedback() {
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        val uri = Uri.parse(com.jurisgames.cambia.ui.Feedback.mailto(version, "Android " + Build.VERSION.RELEASE))
        runCatching { startActivity(Intent(Intent.ACTION_SENDTO, uri)) }.onFailure { browse(com.jurisgames.cambia.ui.Feedback.ISSUES) }
    }

    private fun browse(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    private fun offer(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val srcs = uris.mapNotNull(::srcOf)
        Incoming.offer(srcs, uris.size - srcs.size)
    }

    /** Share > Cambia (one or many) and Open with > Cambia: the files join the list. */
    private fun incoming(i: Intent?) {
        i ?: return
        val uris: List<Uri> = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
            Intent.ACTION_VIEW -> listOfNotNull(i.data)
            else -> emptyList()
        }
        offer(uris)
    }

    private fun srcOf(uri: Uri): Src? = runCatching {
        var name = "file"
        var size = 0L
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        val kind = contentResolver.openInputStream(uri)!!.use { kindOf(it) }
        Src(name, size, kind, uri)
    }.getOrNull()

    /** A 96 px picture for the list row (U-C1); a PDF shows its first page. */
    private fun thumb(s: Src, reads: Set<Kind>): ImageBitmap? {
        val uri = s.handle as Uri
        val bmp: Bitmap = if (s.kind == Kind.PDF) {
            val pfd = contentResolver.openFileDescriptor(uri, "r") ?: return null
            PdfRenderer(pfd).use { r ->
                if (r.pageCount == 0) return null
                r.openPage(0).use { page ->
                    val (w, h) = fitInside(page.width * 2, page.height * 2, 144)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(android.graphics.Color.WHITE); page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                }
            }
        } else if (s.kind in reads) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (w, h) = fitInside(info.size.width, info.size.height, 144)
                d.setTargetSize(w, h)
            }
        } else return null
        return bmp.asImageBitmap()
    }

    private fun lastResults(): List<OutFile> = outDir.listFiles().orEmpty().filter { it.isFile && it.length() > 0 }.sortedBy { it.name }.map { f ->
        val fmt = Fmt.entries.firstOrNull { it.ext == f.extension.lowercase() } ?: Fmt.JPG
        OutFile(f, f.name, fmt.mime)
    }

    private fun savedText(n: Int, of: Int, last: String, where: String): String = when {
        n == 0 -> tr("Couldn't save the files. Try Share instead.")
        n == 1 && of == 1 -> tr("Saved “{name}” in {dir}", "name" to last, "dir" to where)
        n == of -> tr("Saved {files} in {dir}", "files" to files(n), "dir" to where)
        else -> tr("Saved {files} of {all} in {dir}", "files" to files(n), "all" to of, "dir" to where)
    }

    private fun view(uri: Uri, mime: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
    }

    /** The Downloads/Cambia folder in the Files app; else the phone's Downloads list. */
    private fun showFolder() {
        val dir = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download/Cambia")
        val ok = runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(dir, DocumentsContract.Document.MIME_TYPE_DIR).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.isSuccess
        if (!ok) runCatching { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
    }

    private fun saveInTree(tree: Uri, outs: List<OutFile>): Saved {
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        var n = 0
        var last = ""
        var first: Pair<Uri, String>? = null
        for (o in outs) {
            val u = runCatching { DocumentsContract.createDocument(contentResolver, dir, o.mime, o.name) }.getOrNull() ?: continue
            if (runCatching { contentResolver.openOutputStream(u)!!.use { o.file.inputStream().use { i -> i.copyTo(it) } } }.isSuccess) {
                n++; last = o.name
                if (first == null) first = u to o.mime
            }
        }
        val f = first
        return Saved(savedText(n, outs.size, last, tr("the folder you picked")), n == outs.size, if (f != null && n == 1) ({ view(f.first, f.second) }) else null, tr("Open"))
    }

    /** Into Downloads/Cambia (Android 10+, no permission needed); Android 9 asks for a folder once. */
    private fun save(outs: List<OutFile>, done: (Saved?) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) {
            val kept = getPreferences(MODE_PRIVATE).getString(TREE, null)?.let(Uri::parse)
            val usable = kept != null && contentResolver.persistedUriPermissions.any { it.uri == kept && it.isWritePermission }
            if (usable) {
                Thread { val s = saveInTree(kept!!, outs); runOnUiThread { done(s) } }.start()
                return
            }
            pendingSave = outs to done
            pickFolder.launch(null)
            return
        }
        Thread {
            var n = 0
            var last = ""
            var first: Pair<Uri, String>? = null
            for (o in outs) {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, o.name)
                    put(MediaStore.Downloads.MIME_TYPE, o.mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "Download/Cambia")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = runCatching { contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) }.getOrNull() ?: continue
                val ok = runCatching { contentResolver.openOutputStream(uri)!!.use { out -> o.file.inputStream().use { it.copyTo(out) } } }.isSuccess
                if (!ok) { runCatching { contentResolver.delete(uri, null, null) }; continue }
                contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                // the name it really got (Android adds " (1)" when the name is taken) (APP-RULE 280)
                last = runCatching { contentResolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull() ?: o.name
                if (first == null) first = uri to o.mime
                n++
            }
            val f = first
            val s = when {
                f == null -> Saved(savedText(0, outs.size, "", ""), false)
                n == 1 -> Saved(savedText(n, outs.size, last, tr("Downloads/Cambia")), n == outs.size, { view(f.first, f.second) }, tr("Open"))
                else -> Saved(savedText(n, outs.size, last, tr("Downloads/Cambia")), n == outs.size, ::showFolder, tr("Show in Files"))
            }
            runOnUiThread { done(s) }
        }.start()
    }

    private fun share(outs: List<OutFile>): String? {
        val uris = outs.map { FileProvider.getUriForFile(this, "$packageName.files", it.file) }
        val mime = outs.map { it.mime }.distinct().singleOrNull() ?: if (outs.all { it.mime.startsWith("image/") }) "image/*" else "*/*"
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.type = mime
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, tr("Share")))
        return null
    }
}
