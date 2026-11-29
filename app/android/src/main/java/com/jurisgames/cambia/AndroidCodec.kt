package com.jurisgames.cambia

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import com.jurisgames.cambia.core.Codec
import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.Locked
import com.jurisgames.cambia.core.PDF_DPI
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.core.Unreadable
import com.jurisgames.cambia.core.fitInside
import java.io.File
import java.io.OutputStream

/** Android's own decoders and encoders: nothing leaves the phone, and the app has no network permission at all. */
class AndroidCodec(private val resolver: ContentResolver, private val cache: File) : Codec<Bitmap> {
    override val reads: Set<Kind> = buildSet {
        addAll(listOf(Kind.JPG, Kind.PNG, Kind.WEBP, Kind.GIF, Kind.BMP, Kind.HEIC, Kind.PDF))
        if (Build.VERSION.SDK_INT >= 31) add(Kind.AVIF)
    }
    override val writes: Set<Fmt> = setOf(Fmt.JPG, Fmt.PNG, Fmt.WEBP, Fmt.PDF)

    /** Pictures bigger than this many pixels are drawn smaller (a 200 MP photo would not fit in memory). */
    private val maxPixels = 48_000_000L

    /** The last picture was made smaller than asked to fit in memory: the results say so (UX review U-C13). */
    override var shrunk = false
        private set

    override fun pictures(src: Src, maxSide: Int, count: (Int) -> Unit, each: (Bitmap) -> Unit) {
        val uri = src.handle as Uri
        shrunk = false
        if (src.kind == Kind.PDF) return pdfPages(uri, maxSide, count, each)
        val bmp = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                d.isMutableRequired = false
                var (w, h) = fitInside(info.size.width, info.size.height, maxSide)
                if (w.toLong() * h > maxPixels) {
                    val s = Math.sqrt(maxPixels.toDouble() / (w.toLong() * h))
                    w = (w * s).toInt().coerceAtLeast(1); h = (h * s).toInt().coerceAtLeast(1)
                    shrunk = true
                }
                if (w != info.size.width || h != info.size.height) d.setTargetSize(w, h)
            }
        } catch (e: OutOfMemoryError) {
            throw e
        } catch (e: Exception) {
            throw Unreadable(e.javaClass.simpleName)
        }
        try { each(bmp) } finally { bmp.recycle() }
    }

    private fun pdfPages(uri: Uri, maxSide: Int, count: (Int) -> Unit, each: (Bitmap) -> Unit) {
        // PdfRenderer needs a seekable file: a provider's stream may not be one, so a copy goes to the cache first
        val tmp = File(cache, "in.pdf")
        try {
            resolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } } ?: throw Unreadable()
            val pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = try { PdfRenderer(pfd) } catch (e: SecurityException) { pfd.close(); throw Locked() } catch (e: Exception) { pfd.close(); throw Unreadable() }
            renderer.use { r ->
                if (r.pageCount == 0) throw Unreadable()
                count(r.pageCount)
                for (i in 0 until r.pageCount) {
                    r.openPage(i).use { page ->
                        // points are 1/72 inch: PDF_DPI unless a smaller size was asked for
                        val w0 = (page.width * PDF_DPI / 72f).toInt().coerceAtLeast(1)
                        val h0 = (page.height * PDF_DPI / 72f).toInt().coerceAtLeast(1)
                        val (w, h) = fitInside(w0, h0, if (maxSide > 0) maxSide else 4000)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE) // pages are paper: white, not see-through
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        try { each(bmp) } finally { bmp.recycle() }
                    }
                }
            }
        } finally {
            tmp.delete()
        }
    }

    override fun width(p: Bitmap) = p.width
    override fun height(p: Bitmap) = p.height

    override fun encode(p: Bitmap, fmt: Fmt, quality: Int, out: OutputStream) {
        val format = when (fmt) {
            Fmt.JPG -> Bitmap.CompressFormat.JPEG
            Fmt.PNG -> Bitmap.CompressFormat.PNG
            Fmt.WEBP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            Fmt.PDF -> error("PDF is written by PdfOut")
        }
        // JPG has no see-through: on white, not black
        val src = if (fmt == Fmt.JPG && p.hasAlpha()) {
            Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(p, 0f, 0f, null) } }
        } else p
        try {
            if (!src.compress(format, quality.coerceIn(1, 100), out)) throw Unreadable("encode")
        } finally {
            if (src !== p) src.recycle()
        }
    }
}
