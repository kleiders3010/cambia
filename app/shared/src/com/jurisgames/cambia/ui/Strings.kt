package com.jurisgames.cambia.ui

import java.util.Locale

/**
 * The app's words in the device's language: English, or Spanish (Latin American, "vos") when the device is set to
 * Spanish. Each English text is its own key; anything not in [ES] stays English. Placeholders are `{name}`.
 * The choice is made once at start; `-Dkt.lang=es|en` overrides it (tests).
 */
object Lang {
    @Volatile var spanish: Boolean = pick()

    fun pick(): Boolean = (System.getProperty("kt.lang")?.takeIf { it.isNotEmpty() } ?: Locale.getDefault().language) == "es"
}

fun tr(en: String): String = if (Lang.spanish) ES[en] ?: en else en

fun tr(en: String, vararg args: Pair<String, Any?>): String {
    var s = tr(en)
    for ((k, v) in args) s = s.replace("{$k}", v.toString())
    return s
}

/** "1 file" / "3 files", both languages. */
fun files(n: Int): String = if (n == 1) tr("1 file") else tr("{n} files", "n" to n)

/** A size people read: "840 KB", "3.2 MB". */
fun bytes(n: Long): String = when {
    n < 1024 -> "$n B"
    n < 1024 * 1024 -> "${(n + 512) / 1024} KB"
    else -> String.format(if (Lang.spanish) Locale.forLanguageTag("es-419") else Locale.ENGLISH, "%.1f MB", n / 1048576.0)
}

val ES: Map<String, String> = mapOf(
    // rioplatense ("vos"); every tr() text is checked by tools/session-scripts/cambia_missing.py
    "1 file" to "1 archivo",
    "{n} files" to "{n} archivos",
    "1 file was not converted" to "1 archivo no se convirtió",
    "{n} files were not converted" to "{n} archivos no se convirtieron",
    "Add files" to "Agregar archivos",
    "All pictures in one PDF" to "Todas las imágenes en un PDF",
    "Already a PDF: left out of the new PDF." to "Ya es un PDF: queda afuera del PDF nuevo.",
    "As it is" to "Como está",
    "Back" to "Atrás",
    "Choose files" to "Elegir archivos",
    "Clear the list" to "Vaciar la lista",
    "Convert other files" to "Convertir otros archivos",
    "Convert photos and PDFs on {here}" to "Convertí fotos y PDFs en {here}",
    "Convert to" to "Convertir a",
    "Convert to {fmt}" to "Convertir a {fmt}",
    "Convert {files} to {fmt}" to "Convertir {files} a {fmt}",
    "Converted" to "Convertidos",
    "Converted on {here}. Location, camera and date details are left out of the new files." to "Se convierte en {here}. Los datos de ubicación, cámara y fecha no pasan a los archivos nuevos.",
    "Converting {done} of {total}…" to "Convirtiendo {done} de {total}…",
    "Copied {files}. Paste them in a chat, an email or a folder." to "Se copiaron {files}. Pegalos en un chat, un email o una carpeta.",
    "Copied “{name}”. Paste it in a chat, an email or a folder." to "Se copió “{name}”. Pegalo en un chat, un email o una carpeta.",
    "Copy" to "Copiar",
    "Couldn't save the files there. Pick another folder." to "No se pudieron guardar los archivos ahí. Elegí otra carpeta.",
    "Couldn't save the files. Try Share instead." to "No se pudieron guardar los archivos. Probá con Compartir.",
    "Downloads/Cambia" to "Descargas/Cambia",
    "Online converter websites see every file you upload, and some send back files with malware. Cambia converts on {here} instead. On Android it has no internet permission at all, so it can't send your files anywhere: you can check that in the app's permissions. No account, no ads, nothing is collected." to "Las páginas para convertir archivos en internet ven todo lo que subís, y algunas devuelven archivos con virus. Cambia convierte en {here}. En Android no tiene ningún permiso de internet, así que no puede mandar tus archivos a ningún lado: lo podés ver en los permisos de la app. Sin cuenta, sin anuncios, no se junta nada.",
    "HEIC to JPG, pictures to one PDF, PDF pages to pictures, smaller photos. Nothing is uploaded." to "HEIC a JPG, imágenes a un PDF, páginas de PDF a imágenes, fotos más livianas. No se sube nada.",
    "Large ({px} px)" to "Grande ({px} px)",
    "Letter" to "Carta",
    "Make a PDF" to "Hacer un PDF",
    "Make one PDF of {n} pictures" to "Hacer un PDF con {n} imágenes",
    "Make {n} PDFs" to "Hacer {n} PDFs",
    "Medium ({px} px)" to "Mediana ({px} px)",
    "More" to "Más",
    "Not a picture or PDF: it will be left out" to "No es una imagen ni un PDF: queda afuera",
    "Nothing could be converted." to "No se pudo convertir nada.",
    "OK" to "OK",
    "PDFs in the list are already PDFs: they are left out." to "Los PDFs de la lista ya son PDFs: quedan afuera.",
    "Page" to "Página",
    "Picture's shape" to "Forma de la imagen",
    "Pictures {date}" to "Imágenes {date}",
    "Privacy policy" to "Política de privacidad",
    "Quality" to "Calidad",
    "Remove {name}" to "Sacar {name}",
    "Save" to "Guardar",
    "Save in this folder" to "Guardar en esta carpeta",
    "Saved {files} in {dir}" to "Se guardaron {files} en {dir}",
    "Saved {files} of {all} in {dir}" to "Se guardaron {files} de {all} en {dir}",
    "Saved “{name}” in {dir}" to "Se guardó “{name}” en {dir}",
    "Share" to "Compartir",
    "Size" to "Tamaño",
    "Small ({px} px)" to "Chica ({px} px)",
    "Something went wrong while converting. Nothing was changed; try again." to "Algo falló al convertir. No se cambió nada; probá de nuevo.",
    "Stop" to "Parar",
    "Stopping after this file…" to "Parando después de este archivo…",
    "This PDF has a password. Open it in a PDF app, save a copy without the password, and try that one." to "Este PDF tiene contraseña. Abrilo en una app de PDF, guardá una copia sin contraseña y probá con esa.",
    "This file is damaged or isn't a picture or PDF." to "Este archivo está dañado o no es una imagen ni un PDF.",
    "Too big to convert on this device. Try a smaller size." to "Es demasiado grande para convertirlo en este dispositivo. Probá con un tamaño más chico.",
    "Why your files stay here" to "Por qué tus archivos no salen de acá",
    "the folder you picked" to "la carpeta que elegiste",
    "this computer" to "esta compu",
    "this phone" to "este teléfono",
    "1 file ready, {size}." to "1 archivo listo, {size}.",
    "{n} files ready, {size} in all." to "{n} archivos listos, {size} en total.",
    "{kind} files can't be opened on this device." to "Los archivos {kind} no se pueden abrir en este dispositivo.",
    "{kind}: can't be opened on this device" to "{kind}: no se puede abrir en este dispositivo",
    "{name} page {n}" to "{name} página {n}",
    "{q} (best, bigger files)" to "{q} (la mejor, archivos más pesados)",
    "{q} (good)" to "{q} (buena)",
    "{q} (smaller files)" to "{q} (archivos más livianos)",
)
