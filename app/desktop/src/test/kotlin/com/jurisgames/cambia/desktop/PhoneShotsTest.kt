package com.jurisgames.cambia.desktop

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.OutFile
import com.jurisgames.cambia.core.Problem
import com.jurisgames.cambia.core.Progress
import com.jurisgames.cambia.core.Result
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.ui.CambiaApp
import com.jurisgames.cambia.ui.Env
import com.jurisgames.cambia.ui.Incoming
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The phone's screens (the same Compose UI Android shows), for a review or the store (-Pshots=<folder>, -Pstore=true,
 * -Plang=es); and on a 360 dp phone every fixed button wholly on screen (APP-RULE 196). The phone's own codec isn't
 * here: files and results are stand-ins, the screens are real.
 */
@OptIn(ExperimentalTestApi::class)
class PhoneShotsTest {
    private val store = System.getProperty("kt.shots.store") == "true"
    private val es = System.getProperty("kt.lang") == "es"
    private val out = System.getProperty("kt.shots")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }
    private val work = Files.createTempDirectory("cambia-shots").toFile()

    @Test
    fun phone() = flow(if (store) 1080 else 412, if (store) 1920 else 860, fit = false)

    @Test
    fun everyButtonFitsASmallPhone() { if (!store) flow(360, 760, fit = true) }

    private fun env(converted: List<String>) = Env(
        here = if (es) "este teléfono" else "this phone",
        reads = setOf(Kind.JPG, Kind.PNG, Kind.WEBP, Kind.GIF, Kind.BMP, Kind.HEIC, Kind.AVIF, Kind.PDF),
        writes = setOf(Fmt.JPG, Fmt.PNG, Fmt.WEBP, Fmt.PDF),
        pick = {},
        pickPhotos = {},
        convert = { _, o, w, progress, _ ->
            progress(Progress(converted.size, converted.size))
            // a real kind of failure for the store picture: a PDF with a password (UX review U-C6: not "scan.tiff")
            Result(converted.map { n -> OutFile(File(work, "$n.${o.to.ext}").apply { writeBytes(ByteArray(900_000 + n.length * 37_000)) }, "$n.${o.to.ext}", o.to.mime) },
                if (converted.size > 3) listOf(Problem(if (es) "formulario.pdf" else "form.pdf", w.locked)) else emptyList())
        },
        save = { _, done -> done(null) },
        share = { null },
        emptyHint = com.jurisgames.cambia.ui.tr("Or share photos to Cambia from your gallery. Saved files go to Downloads/Cambia."),
    )

    private fun flow(w: Int, h: Int, fit: Boolean) = runDesktopComposeUiTest(width = w, height = h) {
        val problems = mutableListOf<String>()
        val photos = listOf("IMG_2041", "IMG_2042", "IMG_2045", "IMG_2051", "IMG_2060")
        val e = env(photos)
        setContent {
            if (store) androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(2.625f)) { CambiaApp(e) }
            else CambiaApp(e)
        }
        fun shot(name: String) {
            if (fit || store) problems += buttonsFit(w, name, 0)
            if (fit) return
            val o = out ?: return
            waitForIdle()
            val roots = onAllNodes(isRoot())
            val count = roots.fetchSemanticsNodes().size
            val base = roots[0].captureToImage().toAwtImage()
            val img = java.awt.image.BufferedImage(base.getWidth(null), base.getHeight(null), java.awt.image.BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.drawImage(base, 0, 0, null)
            for (i in 1 until count) {
                val top = roots[i].captureToImage().toAwtImage()
                g.color = java.awt.Color(0, 0, 0, 90)
                g.fillRect(0, 0, img.width, img.height)
                g.drawImage(top, (img.width - top.getWidth(null)) / 2, (img.height - top.getHeight(null)) / 2, null)
            }
            g.dispose()
            javax.imageio.ImageIO.write(img, "png", File(o, (if (store) "store-" else "phone-") + "$name.png"))
        }
        fun waitTag(t: String) = waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag(t), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        waitTag("pick")
        shot("1-start")
        // five iPhone photos shared from the gallery
        Incoming.offer(photos.mapIndexed { i, n -> Src("$n.HEIC", 2_400_000L + i * 310_000L, Kind.HEIC, n) })
        waitTag("convert")
        shot("2-files")
        onAllNodes(hasTestTag("to-pdf"))[0].performClick()
        waitTag("page-A4")
        onAllNodes(hasTestTag("page-A4"))[0].performClick()
        shot("3-pdf")
        onAllNodes(hasTestTag("to-jpg"))[0].performClick()
        onAllNodes(hasTestTag("convert"))[0].performClick()
        waitTag("resultInfo")
        shot("4-done")
        onAllNodes(hasTestTag("menu"))[0].performClick()
        waitTag("about")
        onAllNodes(hasTestTag("about"))[0].performClick()
        waitTag("aboutDialog")
        shot("5-why")
        check(problems.isEmpty()) { problems.joinToString("\n") }
    }
}
