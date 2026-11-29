package com.jurisgames.cambia.desktop

import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.Options
import com.jurisgames.cambia.core.Page
import com.jurisgames.cambia.core.PdfOut
import com.jurisgames.cambia.core.Size
import com.jurisgames.cambia.core.Words
import com.jurisgames.cambia.core.convert
import com.jurisgames.cambia.core.exifOrientation
import com.jurisgames.cambia.core.freeName
import com.jurisgames.cambia.core.kindOf
import org.apache.pdfbox.Loader
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

class ConvertTest {
    private val dir = Files.createTempDirectory("cambia-test").toFile()
    private val codec = DesktopCodec()
    private val words = Words("Pictures 2026-11-29", { n, i -> "$n page $i" }, "unreadable", { "can't ${it.label}" }, "locked", "already pdf", "too big")

    private fun png(name: String, w: Int, h: Int, alpha: Boolean = false): File {
        val img = BufferedImage(w, h, if (alpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB)
        img.createGraphics().apply { color = Color.RED; fillRect(0, 0, w / 2, h); dispose() } // left half red; with alpha the rest is see-through
        return File(dir, name).also { ImageIO.write(img, "png", it) }
    }

    /** A JPEG with an EXIF APP1 segment that says orientation [o]. */
    private fun jpegWithOrientation(o: Int, w: Int, h: Int): ByteArray {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        img.createGraphics().apply { color = Color.BLUE; fillRect(0, 0, w, h / 4); dispose() } // a blue band along the top
        val plain = ByteArrayOutputStream().also { ImageIO.write(img, "jpg", it) }.toByteArray()
        // big-endian TIFF, one IFD entry: 0x0112 SHORT 1 = o
        val tiff = byteArrayOf(0x4D, 0x4D, 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, o.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)
        val body = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val len = body.size + 2
        val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (len shr 8).toByte(), len.toByte()) + body
        return plain.copyOfRange(0, 2) + app1 + plain.copyOfRange(2, plain.size)
    }

    @Test
    fun whatAFileIsComesFromItsBytes() {
        check(kindOf(png("a.png", 4, 4).readBytes()) == Kind.PNG)
        check(kindOf(jpegWithOrientation(1, 4, 4)) == Kind.JPG)
        check(kindOf("%PDF-1.4".toByteArray()) == Kind.PDF)
        check(kindOf(byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray()) == Kind.HEIC) // pinned: iPhone photos
        check(kindOf(byteArrayOf(0, 0, 0, 24) + "ftypavif".toByteArray()) == Kind.AVIF)
        check(kindOf("RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray()) == Kind.WEBP)
        check(kindOf("hello".toByteArray()) == Kind.OTHER)
    }

    @Test
    fun namesNeverCollide() {
        check(freeName("IMG_1.jpg", setOf("img_1.jpg")) { false } == "IMG_1 (2).jpg") // pinned: case-insensitive like Windows
        check(freeName("a.pdf", emptySet()) { it == "a.pdf" || it == "a (2).pdf" } == "a (3).pdf") // pinned: "(n)" counting goes on past taken names
    }

    @Test
    fun phonePhotosComeOutUpright() {
        for (o in 1..8) check(exifOrientation(jpegWithOrientation(o, 8, 4)) == o) { "orientation $o read" }
        // 6 = turned right: a 8x4 picture with a blue top band becomes 4x8 with the band on the right
        val f = File(dir, "turned.jpg").also { it.writeBytes(jpegWithOrientation(6, 80, 40)) }
        val r = convert(codec, listOf(srcOf(f)!!), Options(to = Fmt.PNG), File(dir, "out1"), words)
        val out = ImageIO.read(r.files.single().file)
        check(out.width == 40 && out.height == 80) { "turned: ${out.width}x${out.height}" } // pinned: EXIF 6 turns the picture right
        check(Color(out.getRGB(38, 40)).blue > 150 && Color(out.getRGB(2, 40)).blue < 100) { "the top band is now on the right" }
    }

    @Test
    fun seeThroughBecomesWhiteInJpgAndSizesShrink() {
        val f = png("logo.png", 400, 200, alpha = true)
        val r = convert(codec, listOf(srcOf(f)!!), Options(to = Fmt.JPG, size = Size.SMALL), File(dir, "out2"), words)
        val out = r.files.single()
        check(out.name == "logo.jpg") // pinned: the name stays, the ending changes
        val img = ImageIO.read(out.file)
        check(img.width == 400 && img.height == 200) { "never grown: ${img.width}" } // pinned: a smaller size never grows a picture
        val c = Color(img.getRGB(350, 100))
        check(c.red > 240 && c.green > 240 && c.blue > 240) { "see-through is white, not black: $c" }
        val big = png("big.png", 3000, 1000)
        val r2 = convert(codec, listOf(srcOf(big)!!), Options(to = Fmt.JPG, size = Size.SMALL), File(dir, "out3"), words)
        val small = ImageIO.read(r2.files.single().file)
        check(small.width == 800 && small.height == 267) { "${small.width}x${small.height}" } // pinned: Size.SMALL = 800 on the long side
    }

    @Test
    fun picturesBecomeOnePdfAndAPdfBecomesPictures() {
        val a = png("a.png", 300, 400)
        val b = png("b.png", 600, 300)
        val r = convert(codec, listOf(srcOf(a)!!, srcOf(b)!!), Options(to = Fmt.PDF, page = Page.A4), File(dir, "out4"), words)
        val pdf = r.files.single()
        check(pdf.name == "Pictures 2026-11-29.pdf") { pdf.name }
        Loader.loadPDF(pdf.file).use { d ->
            check(d.numberOfPages == 2) // pinned: one page per picture
            check(d.getPage(1).mediaBox.width > d.getPage(1).mediaBox.height) { "a wide picture gets a sideways page" }
        }
        // and back: one PNG per page, named by page
        val back = convert(codec, listOf(srcOf(pdf.file)!!), Options(to = Fmt.PNG), File(dir, "out5"), words)
        check(back.files.map { it.name } == listOf("Pictures 2026-11-29 page 1.png", "Pictures 2026-11-29 page 2.png")) { back.files.map { it.name }.toString() } // pinned: PDF pages are named by page
    }

    @Test
    fun aBadFileIsNamedAndTheRestStillConvert() {
        val bad = File(dir, "notes.png").also { it.writeText("not a picture") }
        val good = png("ok.png", 10, 10)
        val heic = File(dir, "IMG.heic").also { it.writeBytes(byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + ByteArray(40)) }
        val r = convert(codec, listOfNotNull(srcOf(bad), srcOf(good), srcOf(heic)), Options(to = Fmt.JPG), File(dir, "out6"), words)
        check(r.files.map { it.name } == listOf("ok.jpg"))
        check(r.problems.map { it.name to it.why } == listOf("notes.png" to "unreadable", "IMG.heic" to "can't HEIC")) { r.problems.map { it.name to it.why }.toString() }
    }

    @Test
    fun thePdfWriterMakesAFileOthersOpen() {
        val jpg = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()
        val f = File(dir, "w.pdf")
        f.outputStream().use { o -> PdfOut(o, Page.FIT).use { it.addJpeg(jpg, 20, 10); it.addJpeg(jpg, 20, 10) } }
        Loader.loadPDF(f).use { check(it.numberOfPages == 2) }
        check(f.length() < 4000) { "the JPEG goes in as it is: ${f.length()} bytes" }
    }
}
