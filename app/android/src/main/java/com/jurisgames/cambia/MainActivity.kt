package com.jurisgames.cambia

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.content.FileProvider
import com.jurisgames.cambia.core.OutFile
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.core.convert
import com.jurisgames.cambia.core.kindOf
import com.jurisgames.cambia.ui.CambiaApp
import com.jurisgames.cambia.ui.Env
import com.jurisgames.cambia.ui.Incoming
import com.jurisgames.cambia.ui.files
import com.jurisgames.cambia.ui.tr
import java.io.File

class MainActivity : ComponentActivity() {
    private var onPicked: ((List<Src>) -> Unit)? = null
    private var pendingSave: Pair<List<OutFile>, (String?) -> Unit>? = null

    private val pick = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val done = onPicked ?: return@registerForActivityResult
        onPicked = null
        done(uris.mapNotNull(::srcOf))
    }

    // Android 9 has no MediaStore Downloads for apps: the person picks a folder once per save
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val (outs, done) = pendingSave ?: return@registerForActivityResult
        pendingSave = null
        if (tree == null) return@registerForActivityResult done(null)
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        var n = 0
        var last = ""
        for (o in outs) {
            val u = runCatching { DocumentsContract.createDocument(contentResolver, dir, o.mime, o.name) }.getOrNull() ?: continue
            if (runCatching { contentResolver.openOutputStream(u)!!.use { o.file.inputStream().use { i -> i.copyTo(it) } } }.isSuccess) { n++; last = o.name }
        }
        done(savedText(n, outs.size, last, tr("the folder you picked")))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        incoming(intent)
        val codec = AndroidCodec(contentResolver, cacheDir)
        val env = Env(
            here = tr("this phone"),
            reads = codec.reads,
            writes = codec.writes,
            pick = { done -> onPicked = done; pick.launch(arrayOf("image/*", "application/pdf")) },
            convert = { srcs, o, w, progress, stop -> convert(codec, srcs, o, File(cacheDir, "out"), w, progress, stop) },
            save = ::save,
            share = ::share,
            openPrivacy = { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://apps.jurisgames.com/privacy/#cambia"))) } },
        )
        setContent { CambiaApp(env, dark = isSystemInDarkTheme()) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming(intent)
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
        if (uris.isNotEmpty()) Incoming.srcs = uris.mapNotNull(::srcOf)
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

    private fun savedText(n: Int, of: Int, last: String, where: String): String? = when {
        n == 0 -> tr("Couldn't save the files. Try Share instead.")
        n == 1 && of == 1 -> tr("Saved “{name}” in {dir}", "name" to last, "dir" to where)
        n == of -> tr("Saved {files} in {dir}", "files" to files(n), "dir" to where)
        else -> tr("Saved {files} of {all} in {dir}", "files" to files(n), "all" to of, "dir" to where)
    }

    /** Into Downloads/Cambia (Android 10+, no permission needed); Android 9 asks for a folder. */
    private fun save(outs: List<OutFile>, done: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < 29) {
            pendingSave = outs to done
            pickFolder.launch(null)
            return
        }
        Thread {
            var n = 0
            var last = ""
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
                n++
            }
            val msg = savedText(n, outs.size, last, tr("Downloads/Cambia"))
            runOnUiThread { done(msg) }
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
