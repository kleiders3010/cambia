package com.jurisgames.cambia.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.jurisgames.cambia.core.Fmt
import com.jurisgames.cambia.core.Kind
import com.jurisgames.cambia.core.OutFile
import com.jurisgames.cambia.core.Options
import com.jurisgames.cambia.core.Result
import com.jurisgames.cambia.core.Src
import com.jurisgames.cambia.ui.CambiaApp
import com.jurisgames.cambia.ui.Env
import com.jurisgames.cambia.ui.ES
import com.jurisgames.cambia.ui.Incoming
import com.jurisgames.cambia.ui.Nav
import com.jurisgames.cambia.ui.Session
import com.jurisgames.cambia.ui.convertLabel
import com.jurisgames.cambia.ui.emptyLine
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Guards for the cold UX review of 2026-11-29 (research/ux-review-2026-11-29/cambia.md), one per finding that a
 *  screen test can hold. */
@OptIn(ExperimentalTestApi::class)
class UxFlowTest {
    private val work = Files.createTempDirectory("cambia-ux").toFile()
    private var lastOrder = listOf<String>()

    private fun env(reads: Set<Kind> = setOf(Kind.JPG, Kind.PNG, Kind.HEIC, Kind.PDF)) = Env(
        here = "this phone",
        reads = reads,
        writes = setOf(Fmt.JPG, Fmt.PNG, Fmt.PDF),
        pick = {},
        convert = { srcs, o, _, _, _ ->
            lastOrder = srcs.map { it.name }
            Result(srcs.map { s -> OutFile(File(work, "${s.name}.${o.to.ext}").apply { writeBytes(ByteArray(10)) }, "${s.name}.${o.to.ext}", o.to.mime) }, emptyList())
        },
        save = { _, done -> done(null) },
        share = null,
    )

    private fun src(n: String, k: Kind = Kind.JPG) = Src(n, 1000L + n.length, k, n)

    @Test
    fun sendFeedbackIsInTheMainMenuAndOpensAnEmailDraft() = runDesktopComposeUiTest(412, 860) {
        // item 41 (2026-11-21, every app): Send feedback in the main menu. Cambia has no network, so it is an email draft.
        var sent = 0
        setContent { CambiaApp(env().let { e -> Env(e.here, e.reads, e.writes, e.pick, convert = e.convert, save = e.save, share = null, sendFeedback = { sent++ }) }) }
        onNode(hasTestTag("menu")).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("feedbackMenu")).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasTestTag("feedbackMenu")).performClick()
        runOnIdle { check(sent == 1) { "Send feedback opens the draft" } } // pinned: item 41
        val m = com.jurisgames.cambia.ui.Feedback.mailto("1.0.2", "Android 15")
        check(m.startsWith("mailto:hello@jurisgames.com?subject=")) { m }
        check(m.contains("Cambia%201.0.2%2C%20Android%2015")) { m } // version and system release only
    }

    @Test
    fun backFromResultsGoesToTheSameList() = runDesktopComposeUiTest(412, 860) {
        // U-C3: Back closed the app from the results
        val session = Session()
        setContent { CambiaApp(env(), session = session) }
        Incoming.offer(listOf(src("a.jpg"), src("b.jpg")))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("convert")).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasTestTag("convert"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("resultInfo")).fetchSemanticsNodes().isNotEmpty() }
        runOnIdle { check(Nav.back()) { "Back is handled on the results" } }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("convert")).fetchSemanticsNodes().isNotEmpty() }
        check(session.picked.map { it.name } == listOf("a.jpg", "b.jpg")) // pinned: the list stays as it was
        runOnIdle { check(!Nav.back()) { "on the list, Back sends the app to the background (never finishes it)" } }
    }

    @Test
    fun filesArrivingOverUnsavedResultsWaitForTheNextConversion() = runDesktopComposeUiTest(412, 860) {
        // U-C7: a share-in wiped unsaved results
        val session = Session()
        setContent { CambiaApp(env(), session = session) }
        Incoming.offer(listOf(src("a.jpg")))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("convert")).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasTestTag("convert"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("resultInfo")).fetchSemanticsNodes().isNotEmpty() }
        Incoming.offer(listOf(src("late.jpg")), failed = 1)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("notice")).fetchSemanticsNodes().isNotEmpty() }
        check(onAllNodes(hasTestTag("resultInfo")).fetchSemanticsNodes().isNotEmpty()) { "results still on screen" }
        check(session.waiting.map { it.name } == listOf("late.jpg"))
        check(onAllNodes(hasText("1 file couldn't be opened.", substring = true)).fetchSemanticsNodes().isNotEmpty()) { "a file that couldn't be opened is said" }
        onAllNodes(hasTestTag("back"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { session.picked.size == 2 }
    }

    @Test
    fun thePdfsPageOrderCanBeChanged() = runDesktopComposeUiTest(412, 1200) {
        // U-C1: no way to see or set the page order
        val session = Session()
        session.options = Options(to = Fmt.PDF)
        setContent { CambiaApp(env(), session = session) }
        Incoming.offer(listOf(src("p1.jpg"), src("p2.jpg"), src("p3.jpg")))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("up-p3.jpg")).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasTestTag("up-p3.jpg"))[0].performClick()
        onAllNodes(hasTestTag("up-p3.jpg"))[0].performClick()
        onAllNodes(hasTestTag("convert"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { lastOrder.isNotEmpty() }
        check(lastOrder == listOf("p3.jpg", "p1.jpg", "p2.jpg")) { lastOrder.toString() } // pinned: the PDF follows the list's order
    }

    @Test
    fun theChosenFormatAndTheButtonNeverDeadEnd() = runDesktopComposeUiTest(412, 860) {
        // U-C11: removing the pictures with PDF chosen left no chip and "Make 0 PDFs"
        val session = Session()
        setContent { CambiaApp(env(), session = session) }
        Incoming.offer(listOf(src("a.jpg"), src("doc.pdf", Kind.PDF)))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("to-pdf")).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasTestTag("to-pdf"))[0].performClick()
        onAllNodes(hasTestTag("remove-a.jpg"))[0].performClick()
        waitUntil(timeoutMillis = 5_000) { session.options.to == Fmt.JPG }
        check(convertLabel(Options(to = Fmt.PDF), 0, 1).none { it.isDigit() }) { "never a count of 0" }
    }

    @Test
    fun theEmptyScreenOnlyPromisesWhatThisDeviceReads() {
        // U-C2: Windows said "HEIC to JPG" and can't read HEIC
        check("HEIC" !in emptyLine(env(reads = setOf(Kind.JPG, Kind.PNG, Kind.PDF)))) // pinned: no HEIC promise without a HEIC reader
        check("HEIC" in emptyLine(env()))
    }

    @Test
    fun spanishSizesAgreeWithTamano() {
        // U-C15: "Tamaño" is masculine
        check(ES["Medium ({px} px)"]!!.startsWith("Mediano") && ES["Small ({px} px)"]!!.startsWith("Chico")) // pinned: agree with "Tamaño"
    }
}
