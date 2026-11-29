package com.jurisgames.cambia.desktop

import com.jurisgames.cambia.core.Codec
import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.Locked
import com.jurisgames.cambia.core.PDF_DPI
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.core.Unreadable
import com.jurisgames.cambia.core.exifOrientation
import com.jurisgames.cambia.core.fitInside
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.io.OutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/** ImageIO (with TwelveMonkeys for WebP; the JDK's own TIFF reader) and PDFBox, on this computer only. HEIC/AVIF: not
 *  on Windows: the screen and the store say so (UX review U-C2). */
class DesktopCodec : Codec<BufferedImage> {
    override val reads: Set<Kind> = setOf(Kind.JPG, Kind.PNG, Kind.WEBP, Kind.GIF, Kind.BMP, Kind.TIFF, Kind.PDF)
    override val writes: Set<Fmt> = buildSet {
        add(Fmt.JPG); add(Fmt.PNG); add(Fmt.PDF)
        if (ImageIO.getImageWritersByMIMEType("image/webp").hasNext()) add(Fmt.WEBP)
    }

    override fun pictures(src: Src, maxSide: Int, count: (Int) -> Unit, each: (BufferedImage) -> Unit) {
        val f = src.handle as File
        if (src.kind == Kind.PDF) return pdfPages(f, maxSide, count, each)
        val img = try { read(f, maxSide) } catch (e: Exception) { null } ?: throw Unreadable()
        val turned = if (src.kind == Kind.JPG) upright(img, f.inputStream().use { exifOrientation(it.readNBytes(256 * 1024)) }) else img
        each(scaled(turned, maxSide))
    }

    /** The picture, read at a fraction of its size when a smaller size is asked (a 150 MP panorama at "Small" no longer
     *  needs 600 MB first: U-C13); the exact size comes after, in [scaled]. */
    fun read(f: File, maxSide: Int): BufferedImage? {
        ImageIO.createImageInputStream(f).use { iis ->
            iis ?: return null
            val reader = ImageIO.getImageReaders(iis).asSequence().firstOrNull() ?: return null
            try {
                reader.input = iis
                val param = reader.defaultReadParam
                if (maxSide > 0) {
                    val step = maxOf(reader.getWidth(0), reader.getHeight(0)) / maxSide
                    if (step >= 2) param.setSourceSubsampling(step, step, 0, 0)
                }
                return reader.read(0, param)
            } finally {
                reader.dispose()
            }
        }
    }

    private fun pdfPages(f: File, maxSide: Int, count: (Int) -> Unit, each: (BufferedImage) -> Unit) {
        val doc = try { Loader.loadPDF(f) } catch (e: InvalidPasswordException) { throw Locked() } catch (e: Exception) { throw Unreadable() }
        doc.use { d ->
            if (d.isEncrypted && !d.currentAccessPermission.canExtractContent()) throw Locked()
            if (d.numberOfPages == 0) throw Unreadable()
            val r = PDFRenderer(d)
            count(d.numberOfPages)
            val side = if (maxSide > 0) maxSide else 4000
            for (i in 0 until d.numberOfPages) {
                // rendered no bigger than needed: an A0 poster at 200 DPI was 6600 x 9400 before shrinking (U-C13)
                val box = d.getPage(i).mediaBox
                val longest = maxOf(box.width, box.height).coerceAtLeast(1f)
                val dpi = minOf(PDF_DPI.toFloat(), side * 72f / longest).coerceAtLeast(9f)
                val page = r.renderImageWithDPI(i, dpi, ImageType.RGB)
                each(scaled(page, side))
            }
        }
    }

    /** EXIF orientation 1..8 applied (ImageIO ignores it, so phone photos came out sideways). */
    fun upright(img: BufferedImage, o: Int): BufferedImage {
        if (o <= 1 || o > 8) return img
        val w = img.width
        val h = img.height
        val swap = o >= 5
        val ow = if (swap) h else w
        val oh = if (swap) w else h
        val out = BufferedImage(ow, oh, if (img.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
        val row = IntArray(w)
        for (y in 0 until h) {
            img.getRGB(0, y, w, 1, row, 0, w)
            for (x in 0 until w) {
                val (dx, dy) = when (o) {
                    2 -> (w - 1 - x) to y          // mirrored
                    3 -> (w - 1 - x) to (h - 1 - y) // upside down
                    4 -> x to (h - 1 - y)          // mirrored upside down
                    5 -> y to x                    // mirrored, turned
                    6 -> (h - 1 - y) to x          // turned right (most phone portraits)
                    7 -> (h - 1 - y) to (w - 1 - x)
                    else -> y to (w - 1 - x)       // 8: turned left
                }
                out.setRGB(dx, dy, row[x])
            }
        }
        return out
    }

    private fun scaled(img: BufferedImage, maxSide: Int): BufferedImage {
        val (w, h) = fitInside(img.width, img.height, maxSide)
        if (w == img.width && h == img.height) return img
        val out = BufferedImage(w, h, if (img.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            drawImage(img, 0, 0, w, h, null)
            dispose()
        }
        return out
    }

    /** A list row's picture, about 144 px (UX review U-C1); a PDF shows its first page; null when it can't be read. */
    fun thumb(f: File, kind: Kind): BufferedImage? = runCatching {
        if (kind == Kind.PDF) Loader.loadPDF(f).use { d ->
            if (d.numberOfPages == 0) return null
            val box = d.getPage(0).mediaBox
            scaled(PDFRenderer(d).renderImageWithDPI(0, 144f * 72f / maxOf(box.width, box.height).coerceAtLeast(1f), ImageType.RGB), 144)
        } else if (kind in reads) read(f, 144)?.let { img ->
            scaled(if (kind == Kind.JPG) upright(img, f.inputStream().use { exifOrientation(it.readNBytes(256 * 1024)) }) else img, 144)
        } else null
    }.getOrNull()

    override fun width(p: BufferedImage) = p.width
    override fun height(p: BufferedImage) = p.height

    override fun encode(p: BufferedImage, fmt: Fmt, quality: Int, out: OutputStream) {
        when (fmt) {
            Fmt.PNG -> if (!ImageIO.write(p, "png", out)) throw Unreadable("png")
            Fmt.JPG, Fmt.WEBP -> {
                // JPG has no see-through: on white, not black
                val rgb = if (p.type == BufferedImage.TYPE_INT_RGB) p else BufferedImage(p.width, p.height, BufferedImage.TYPE_INT_RGB).also {
                    it.createGraphics().apply { color = Color.WHITE; fillRect(0, 0, p.width, p.height); drawImage(p, 0, 0, null); dispose() }
                }
                val img = if (fmt == Fmt.WEBP) p else rgb
                val writer = ImageIO.getImageWritersByMIMEType(fmt.mime).next()
                val param = writer.defaultWriteParam
                if (param.canWriteCompressed()) {
                    param.compressionMode = ImageWriteParam.MODE_EXPLICIT
                    if (fmt == Fmt.WEBP) param.compressionType = param.compressionTypes.firstOrNull { it.contains("Lossy", ignoreCase = true) } ?: param.compressionTypes.first()
                    param.compressionQuality = quality.coerceIn(1, 100) / 100f
                }
                ImageIO.createImageOutputStream(out).use { ios ->
                    writer.output = ios
                    // no metadata: location, camera and date details stay behind
                    writer.write(null, IIOImage(img, null, null), param)
                    writer.dispose()
                }
            }
            Fmt.PDF -> error("PDF is written by PdfOut")
        }
    }
}
