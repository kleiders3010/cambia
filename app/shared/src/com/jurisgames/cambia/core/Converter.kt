package com.jurisgames.cambia.core

import java.io.ByteArrayOutputStream
import java.io.File

/** Words the converter needs from the UI (translated there; the core stays language-free). */
class Words(
    /** "Photos 2026-11-29" (a PDF made of several files) */
    val manyName: String,
    /** "{name} page {n}" */
    val pageName: (String, Int) -> String,
    val unreadable: String,
    val cantOpenHere: (Kind) -> String,
    val locked: String,
    val alreadyPdf: String,
    val tooBig: String,
)

/**
 * Converts [srcs] into [dir] (emptied first: it holds only the last results until they are saved or shared).
 * One file at a time, one picture at a time in memory. [progress] gets (files done, files).
 */
fun <P> convert(codec: Codec<P>, srcs: List<Src>, o: Options, dir: File, w: Words, progress: (Int, Int) -> Unit = { _, _ -> }, stop: () -> Boolean = { false }): Result {
    dir.mkdirs()
    dir.listFiles()?.forEach { it.delete() }
    val files = mutableListOf<OutFile>()
    val problems = mutableListOf<Problem>()
    val taken = mutableSetOf<String>()
    fun newFile(want: String, mime: String): OutFile {
        val name = freeName(safeName(want), taken) { File(dir, it).exists() }
        taken += name
        return OutFile(File(dir, name), name, mime)
    }

    fun failed(s: Src, e: Throwable) {
        problems += Problem(s.name, when (e) {
            is Locked -> w.locked
            is OutOfMemoryError -> w.tooBig
            is Unreadable -> if (s.kind in codec.reads || s.kind == Kind.OTHER) w.unreadable else w.cantOpenHere(s.kind)
            else -> w.unreadable
        })
    }

    val maxSide = o.size.px
    if (o.to == Fmt.PDF) {
        val pictures = srcs.filter { it.kind != Kind.PDF }
        srcs.filter { it.kind == Kind.PDF }.forEach { problems += Problem(it.name, w.alreadyPdf) }
        if (o.onePdf && pictures.size > 1) {
            val out = newFile("${w.manyName}.pdf", Fmt.PDF.mime)
            var pages = 0
            out.file.outputStream().buffered().use { stream ->
                PdfOut(stream, o.page).use { pdf ->
                    pictures.forEachIndexed { i, s ->
                        if (stop()) return@forEachIndexed
                        try {
                            if (s.kind !in codec.reads) throw Unreadable()
                            codec.pictures(s, maxSide) { p -> pdf.addJpeg(jpeg(codec, p, o.quality), codec.width(p), codec.height(p)) }
                        } catch (e: Throwable) {
                            if (e is OutOfMemoryError || e is Exception) failed(s, e) else throw e
                        }
                        progress(i + 1, pictures.size)
                    }
                    pages = pdf.pages
                }
            }
            if (pages > 0) files += out else out.file.delete()
        } else {
            pictures.forEachIndexed { i, s ->
                if (stop()) return@forEachIndexed
                val out = newFile("${baseName(s.name)}.pdf", Fmt.PDF.mime)
                try {
                    if (s.kind !in codec.reads) throw Unreadable()
                    out.file.outputStream().buffered().use { stream ->
                        PdfOut(stream, o.page).use { pdf -> codec.pictures(s, maxSide) { p -> pdf.addJpeg(jpeg(codec, p, o.quality), codec.width(p), codec.height(p)) } }
                    }
                    files += out
                } catch (e: Throwable) {
                    out.file.delete(); taken -= out.name
                    if (e is OutOfMemoryError || e is Exception) failed(s, e) else throw e
                }
                progress(i + 1, pictures.size)
            }
        }
        return Result(files, problems)
    }

    srcs.forEachIndexed { i, s ->
        if (stop()) return@forEachIndexed
        val made = mutableListOf<OutFile>()
        try {
            if (s.kind !in codec.reads) throw Unreadable()
            var n = 0
            codec.pictures(s, maxSide) { p ->
                n++
                val name = if (s.kind == Kind.PDF) w.pageName(baseName(s.name), n) else baseName(s.name)
                val out = newFile("$name.${o.to.ext}", o.to.mime)
                made += out
                out.file.outputStream().buffered().use { codec.encode(p, o.to, o.quality, it) }
            }
            if (n == 0) throw Unreadable()
            files += made
        } catch (e: Throwable) {
            made.forEach { it.file.delete(); taken -= it.name }
            if (e is OutOfMemoryError || e is Exception) failed(s, e) else throw e
        }
        progress(i + 1, srcs.size)
    }
    return Result(files, problems)
}

private fun <P> jpeg(codec: Codec<P>, p: P, quality: Int): ByteArray =
    ByteArrayOutputStream().also { codec.encode(p, Fmt.JPG, quality, it) }.toByteArray()
