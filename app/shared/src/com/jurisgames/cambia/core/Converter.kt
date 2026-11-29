package com.jurisgames.cambia.core

import java.io.ByteArrayOutputStream
import java.io.File

/** Words the converter needs from the UI (translated there; the core stays language-free). */
class Words(
    /** "Photos 2026-11-29" (a PDF made of several files) */
    val manyName: String,
    /** "{name} page {n}" ([n] already has its zeros: "07") */
    val pageName: (String, String) -> String,
    /** A kind Cambia reads, but this file could not be read as one. */
    val unreadable: String,
    /** Not a kind Cambia knows at all. */
    val unknown: String,
    val cantOpenHere: (Kind) -> String,
    val locked: String,
    val alreadyPdf: String,
    /** Out of memory with a size that can still go smaller. */
    val tooBig: String,
    /** Out of memory at the smallest size: a smaller size won't help (UX review U-C13). */
    val tooBigHere: String,
    /** The picture was made smaller than asked so it fits in memory. */
    val shrunk: String,
    /** A one-PDF job stopped: (pictures in it, pictures asked for). */
    val partPdf: (Int, Int) -> String,
    /** A PDF's pages stopped: (pages made, pages; 0 = not known). */
    val partPages: (Int, Int) -> String,
)

/**
 * Converts [srcs] into [dir] (emptied first: it holds only the last results until they are saved or shared).
 * One file at a time, one picture at a time in memory. [progress] hears the file and page being made; [stop] is
 * asked before every file and every page (UX review U-C4: a 120-page PDF could not be stopped).
 */
fun <P> convert(codec: Codec<P>, srcs: List<Src>, o: Options, dir: File, w: Words, progress: (Progress) -> Unit = {}, stop: () -> Boolean = { false }): Result {
    dir.mkdirs()
    dir.listFiles()?.forEach { it.delete() }
    val files = mutableListOf<OutFile>()
    val problems = mutableListOf<Problem>()
    val leftOut = mutableListOf<Problem>()
    val notes = mutableListOf<Problem>()
    val notDone = mutableListOf<Src>()
    var stopped = false
    val taken = mutableSetOf<String>()
    fun newFile(want: String, mime: String): OutFile {
        val name = freeName(safeName(want), taken) { File(dir, it).exists() }
        taken += name
        return OutFile(File(dir, name), name, mime)
    }

    fun failed(s: Src, e: Throwable) {
        problems += Problem(s.name, when (e) {
            is Locked -> w.locked
            is OutOfMemoryError -> if (o.size == Size.SMALL) w.tooBigHere else w.tooBig
            is Unreadable -> when {
                s.kind == Kind.OTHER -> w.unknown
                s.kind !in codec.reads -> w.cantOpenHere(s.kind)
                else -> w.unreadable
            }
            else -> w.unreadable
        })
    }

    fun shrunkNote(s: Src) {
        if (codec.shrunk) notes += Problem(s.name, w.shrunk)
    }

    val maxSide = o.size.px
    if (o.to == Fmt.PDF) {
        val pictures = srcs.filter { it.kind != Kind.PDF }
        srcs.filter { it.kind == Kind.PDF }.forEach { leftOut += Problem(it.name, w.alreadyPdf) }
        if (o.onePdf && pictures.size > 1) {
            val out = newFile("${w.manyName}.pdf", Fmt.PDF.mime)
            var pages = 0
            var inIt = 0
            out.file.outputStream().buffered().use { stream ->
                PdfOut(stream, o.page).use { pdf ->
                    for ((i, s) in pictures.withIndex()) {
                        if (stop()) {
                            notDone += pictures.drop(i); stopped = true; break
                        }
                        progress(Progress(i + 1, pictures.size))
                        try {
                            if (s.kind !in codec.reads) throw Unreadable()
                            val before = pdf.pages
                            codec.pictures(s, maxSide) { p -> pdf.addJpeg(jpeg(codec, p, o.quality), codec.width(p), codec.height(p)) }
                            if (pdf.pages > before) inIt++
                            shrunkNote(s)
                        } catch (e: Throwable) {
                            if (e is OutOfMemoryError || e is Exception) failed(s, e) else throw e
                        }
                    }
                    pages = pdf.pages
                }
            }
            if (pages > 0) {
                files += out
                if (stopped) notes += Problem(out.name, w.partPdf(inIt, pictures.size))
            } else out.file.delete()
        } else {
            for ((i, s) in pictures.withIndex()) {
                if (stop()) {
                    notDone += pictures.drop(i); stopped = true; break
                }
                progress(Progress(i + 1, pictures.size))
                val out = newFile("${baseName(s.name)}.pdf", Fmt.PDF.mime)
                try {
                    if (s.kind !in codec.reads) throw Unreadable()
                    out.file.outputStream().buffered().use { stream ->
                        PdfOut(stream, o.page).use { pdf -> codec.pictures(s, maxSide) { p -> pdf.addJpeg(jpeg(codec, p, o.quality), codec.width(p), codec.height(p)) } }
                    }
                    files += out
                    shrunkNote(s)
                } catch (e: Throwable) {
                    out.file.delete(); taken -= out.name
                    if (e is OutOfMemoryError || e is Exception) failed(s, e) else throw e
                }
            }
        }
        return Result(files, problems, leftOut, notes, notDone, stopped)
    }

    for ((i, s) in srcs.withIndex()) {
        if (stop()) {
            notDone += srcs.drop(i); stopped = true; break
        }
        progress(Progress(i + 1, srcs.size))
        val made = mutableListOf<OutFile>()
        var pages = 0
        try {
            if (s.kind !in codec.reads) throw Unreadable()
            var n = 0
            codec.pictures(s, maxSide, { pages = it; progress(Progress(i + 1, srcs.size, 0, it)) }) { p ->
                if (n > 0 && stop()) throw Stopped()
                n++
                val name = if (s.kind == Kind.PDF) w.pageName(baseName(s.name), pageNo(n, pages)) else baseName(s.name)
                val out = newFile("$name.${o.to.ext}", o.to.mime)
                made += out
                out.file.outputStream().buffered().use { codec.encode(p, o.to, o.quality, it) }
                if (pages > 0) progress(Progress(i + 1, srcs.size, n, pages))
            }
            if (n == 0) throw Unreadable()
            files += made
            shrunkNote(s)
        } catch (e: Stopped) {
            // the pages made so far stay, and the screen says how many (U-C5)
            files += made
            notes += Problem(s.name, w.partPages(made.size, pages))
            notDone += srcs.drop(i + 1); stopped = true
            break
        } catch (e: Throwable) {
            made.forEach { it.file.delete(); taken -= it.name }
            if (e is OutOfMemoryError || e is Exception) failed(s, e) else throw e
        }
    }
    return Result(files, problems, leftOut, notes, notDone, stopped)
}

private fun <P> jpeg(codec: Codec<P>, p: P, quality: Int): ByteArray =
    ByteArrayOutputStream().also { codec.encode(p, Fmt.JPG, quality, it) }.toByteArray()
