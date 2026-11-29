package com.jurisgames.cambia.core

import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** What a file really is, from its first bytes (never its name: "photo.jpg" is often a HEIC from an iPhone). */
enum class Kind(val label: String) {
    JPG("JPG"), PNG("PNG"), WEBP("WebP"), GIF("GIF"), BMP("BMP"), HEIC("HEIC"), AVIF("AVIF"), TIFF("TIFF"), PDF("PDF"), OTHER("?");

    val isPicture get() = this != PDF && this != OTHER
}

/** What Cambia writes. */
enum class Fmt(val ext: String, val mime: String, val label: String) {
    JPG("jpg", "image/jpeg", "JPG"), PNG("png", "image/png", "PNG"), WEBP("webp", "image/webp", "WebP"), PDF("pdf", "application/pdf", "PDF");

    val lossy get() = this == JPG || this == WEBP
}

/** Longest side of the pictures written; 0 keeps them as they are (PDF pages: [PDF_DPI]). */
enum class Size(val px: Int) { ORIGINAL(0), LARGE(2560), MEDIUM(1600), SMALL(800) }

/** Page of a PDF made from pictures: the picture's own shape, or a paper size with the picture fitted inside. */
enum class Page(val w: Float, val h: Float) { FIT(0f, 0f), A4(595.28f, 841.89f), LETTER(612f, 792f) }

const val PDF_DPI = 200

data class Options(
    val to: Fmt = Fmt.JPG,
    val quality: Int = 90,
    val size: Size = Size.ORIGINAL,
    val page: Page = Page.FIT,
    /** to PDF: all pictures in one PDF (true) or one PDF per picture */
    val onePdf: Boolean = true,
)

/** A file picked to convert. [handle] is the platform's own reference (a content Uri, a File). */
class Src(val name: String, val bytes: Long, val kind: Kind, val handle: Any)

class OutFile(val file: File, val name: String, val mime: String)

/** A file that could not be converted, and why, in the person's words. */
class Problem(val name: String, val why: String)

/**
 * What a conversion made. [problems]: files that failed (red). [leftOut]: files left out on purpose, as the screen
 * said before ("Already a PDF"; grey, UX review U-C19). [notes]: things to know about files that were made ("made
 * smaller to fit", "has 12 of 40 pages: stopped"). [notDone]: files never started because the person pressed Stop
 * (U-C5), so "Convert the rest" can pick them up.
 */
class Result(
    val files: List<OutFile>,
    val problems: List<Problem>,
    val leftOut: List<Problem> = emptyList(),
    val notes: List<Problem> = emptyList(),
    val notDone: List<Src> = emptyList(),
    val stopped: Boolean = false,
)

/** Where a conversion is: file [file] of [files] (1-based), and page [page] of [pages] inside it (0 = no pages). */
data class Progress(val file: Int, val files: Int, val page: Int = 0, val pages: Int = 0) {
    /** 0..1 for the bar: whole files done plus the share of pages done in this one (UX review U-C4). */
    val fraction: Float get() = if (files <= 0) 0f else ((file - 1).coerceAtLeast(0) + if (pages > 0) page / pages.toFloat() else 0f) / files
}

/** Thrown inside a picture loop when the person pressed Stop (checked before every page, not only every file). */
class Stopped : Exception("stopped")

/** The file can't be read as what it claims to be (damaged, or a kind this device can't open). */
class Unreadable(msg: String = "unreadable") : Exception(msg)

/** A PDF with a password. */
class Locked : Exception("locked")

/** The platform's pictures: Android Bitmaps, desktop BufferedImages. */
interface Codec<P> {
    /** Kinds this device can open. */
    val reads: Set<Kind>

    /** Fmts this device can write. */
    val writes: Set<Fmt>

    /** Each picture of [src] upright (EXIF rotation applied), no longer than [maxSide] on its longest side (0 = as
     *  is); a PDF gives its pages at [PDF_DPI]. [count] hears how many pictures will come (a PDF's page count) before
     *  the first. Each picture is freed after [each] returns. */
    fun pictures(src: Src, maxSide: Int, count: (Int) -> Unit = {}, each: (P) -> Unit)

    /** True when the last [pictures] call had to make a picture smaller than asked so it fits in memory. */
    val shrunk: Boolean get() = false

    fun width(p: P): Int
    fun height(p: P): Int

    /** Writes [p] as [fmt] (not PDF). JPG gets a white background where the picture was see-through. No metadata
     *  is ever written: location, camera and date details stay behind. */
    fun encode(p: P, fmt: Fmt, quality: Int, out: OutputStream)
}

/** What a file is, from its first 32 bytes. */
fun kindOf(head: ByteArray): Kind {
    fun at(i: Int, s: String) = head.size >= i + s.length && s.indices.all { head[i + it] == s[it].code.toByte() }
    fun b(i: Int) = if (i < head.size) head[i].toInt() and 0xFF else -1
    return when {
        b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF -> Kind.JPG
        b(0) == 0x89 && at(1, "PNG") -> Kind.PNG
        at(0, "RIFF") && at(8, "WEBP") -> Kind.WEBP
        at(0, "GIF8") -> Kind.GIF
        at(0, "BM") && head.size >= 14 -> Kind.BMP
        at(0, "%PDF") -> Kind.PDF
        // TIFF (scanners; also DNG raw photos): a real picture, named as such, never "damaged" (UX review U-C6)
        (b(0) == 0x49 && b(1) == 0x49 && b(2) == 0x2A && b(3) == 0) || (b(0) == 0x4D && b(1) == 0x4D && b(2) == 0 && b(3) == 0x2A) -> Kind.TIFF
        at(4, "ftyp") -> when {
            listOf("avif", "avis").any { at(8, it) } -> Kind.AVIF
            listOf("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1").any { at(8, it) } -> Kind.HEIC
            else -> Kind.OTHER
        }
        else -> Kind.OTHER
    }
}

fun kindOf(input: InputStream): Kind = input.use { kindOf(it.readNBytes(32)) }

/** The name without its extension ("IMG_1234.HEIC" -> "IMG_1234"); a name that is only an extension stays. */
/** Page [n] of [pages] with zeros in front, so "page 02" sorts before "page 10" in a file manager (U-C16). */
fun pageNo(n: Int, pages: Int): String = n.toString().padStart(maxOf(1, pages).toString().length, '0')

fun baseName(name: String): String {
    val n = name.substringAfterLast('/').substringAfterLast('\\').trim()
    val dot = n.lastIndexOf('.')
    return (if (dot > 0) n.substring(0, dot) else n).ifBlank { "file" }
}

/** Characters no file system takes are replaced; the name stays readable. */
fun safeName(name: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimEnd('.').ifBlank { "file" }.take(120)

/** [want] in [dir], or "want (2).ext", "want (3).ext"... when taken (by a file there or by [taken]). */
fun freeName(want: String, taken: Set<String>, exists: (String) -> Boolean): String {
    val base = want.substringBeforeLast('.')
    val ext = want.substringAfterLast('.', "")
    var n = 1
    var name = want
    while (name.lowercase() in taken.map { it.lowercase() } || exists(name)) {
        n++
        name = if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext"
    }
    return name
}

/** EXIF orientation (1..8) of a JPEG from its first bytes; 1 when there is none. (Android's decoder applies it
 *  itself; the desktop's ImageIO doesn't.) */
fun exifOrientation(jpeg: ByteArray): Int {
    fun u16(i: Int, le: Boolean) = if (le) (jpeg[i].toInt() and 0xFF) or ((jpeg[i + 1].toInt() and 0xFF) shl 8)
    else ((jpeg[i].toInt() and 0xFF) shl 8) or (jpeg[i + 1].toInt() and 0xFF)
    fun u32(i: Int, le: Boolean) = if (le) u16(i, true).toLong() or (u16(i + 2, true).toLong() shl 16)
    else (u16(i, false).toLong() shl 16) or u16(i + 2, false).toLong()
    try {
        if (jpeg.size < 4 || (jpeg[0].toInt() and 0xFF) != 0xFF || (jpeg[1].toInt() and 0xFF) != 0xD8) return 1
        var i = 2
        while (i + 4 <= jpeg.size) {
            if ((jpeg[i].toInt() and 0xFF) != 0xFF) return 1
            val marker = jpeg[i + 1].toInt() and 0xFF
            val len = u16(i + 2, false)
            if (marker == 0xDA || marker == 0xD9) return 1
            if (marker == 0xE1 && i + 10 <= jpeg.size && String(jpeg, i + 4, 4, Charsets.ISO_8859_1) == "Exif") {
                val t = i + 10 // TIFF header
                val le = jpeg[t].toInt() == 'I'.code
                val ifd = t + u32(t + 4, le).toInt()
                val count = u16(ifd, le)
                for (k in 0 until count) {
                    val e = ifd + 2 + k * 12
                    if (e + 12 > jpeg.size) return 1
                    if (u16(e, le) == 0x0112) return u16(e + 8, le).takeIf { it in 1..8 } ?: 1
                }
                return 1
            }
            i += 2 + len
        }
    } catch (_: IndexOutOfBoundsException) {
    }
    return 1
}

/** (w, h) scaled so the longest side is at most [maxSide] (0 = no limit); never grows a picture. */
fun fitInside(w: Int, h: Int, maxSide: Int): Pair<Int, Int> {
    if (maxSide <= 0 || (w <= maxSide && h <= maxSide)) return w to h
    val s = maxSide.toDouble() / maxOf(w, h)
    return maxOf(1, Math.round(w * s).toInt()) to maxOf(1, Math.round(h * s).toInt())
}

/**
 * A PDF of JPEG pictures, written straight to a file as pages are added (memory stays one picture). The pictures go
 * in as they are (DCTDecode), so the PDF is about the size of the JPEGs. Pure Kotlin: the same on phone and computer.
 */
class PdfOut(private val out: OutputStream, private val page: Page) : AutoCloseable {
    private var pos = 0L
    private val offsets = mutableListOf<Long>() // object n is offsets[n-1]
    private val pageIds = mutableListOf<Int>()

    init {
        write("%PDF-1.4\n%âãÏÓ\n")
        offsets += 0L // 1: catalog (written at close)
        offsets += 0L // 2: pages (written at close)
    }

    private fun write(s: String) = write(s.toByteArray(Charsets.ISO_8859_1))
    private fun write(b: ByteArray) {
        out.write(b); pos += b.size
    }

    private fun newObject(): Int {
        offsets += pos
        return offsets.size
    }

    private fun objectAt(n: Int) {
        offsets[n - 1] = pos
    }

    /** One page with one JPEG picture of [w] x [h] pixels. */
    fun addJpeg(jpeg: ByteArray, w: Int, h: Int) {
        val img = newObject()
        write("$img 0 obj\n<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n")
        write(jpeg)
        write("\nendstream\nendobj\n")
        // page size in points; FIT keeps the picture's shape with its long side as A4's
        val (pw, ph) = if (page == Page.FIT) {
            val s = Page.A4.h / maxOf(w, h)
            w * s to h * s
        } else if (w > h) page.h to page.w else page.w to page.h
        val margin = if (page == Page.FIT) 0f else 28.35f // 1 cm
        val s = minOf((pw - 2 * margin) / w, (ph - 2 * margin) / h)
        val dw = w * s
        val dh = h * s
        val x = (pw - dw) / 2
        val y = (ph - dh) / 2
        val content = "q ${f(dw)} 0 0 ${f(dh)} ${f(x)} ${f(y)} cm /Im0 Do Q\n".toByteArray(Charsets.ISO_8859_1)
        val c = newObject()
        write("$c 0 obj\n<< /Length ${content.size} >>\nstream\n")
        write(content)
        write("endstream\nendobj\n")
        val p = newObject()
        write("$p 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${f(pw)} ${f(ph)}] /Resources << /XObject << /Im0 $img 0 R >> >> /Contents $c 0 R >>\nendobj\n")
        pageIds += p
    }

    val pages get() = pageIds.size

    override fun close() {
        objectAt(1)
        write("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        objectAt(2)
        write("2 0 obj\n<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count ${pageIds.size} >>\nendobj\n")
        val xref = pos
        val sb = StringBuilder("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        for (o in offsets) sb.append(String.format("%010d 00000 n \n", o))
        sb.append("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        write(sb.toString())
        out.flush()
    }

    private fun f(v: Float) = String.format(java.util.Locale.ROOT, "%.2f", v)
}
