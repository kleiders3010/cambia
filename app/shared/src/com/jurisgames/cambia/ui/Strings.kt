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
    else -> String.format(if (Lang.spanish) Locale.forLanguageTag("es-AR") else Locale.ENGLISH, "%.1f MB", n / 1048576.0)
}

val ES: Map<String, String> = mapOf(
    // rioplatense ("vos"); every tr() text is checked by tools/session-scripts/cambia_missing.py
    "1 file" to "1 archivo",
    "{n} files" to "{n} archivos",
    "1 file was not converted" to "1 archivo no se convirtió",
    "{n} files were not converted" to "{n} archivos no se convirtieron",
    "Add files" to "Agregar archivos",
    "All pictures in one PDF" to "Todas las imágenes en un PDF",
    "As it is" to "Como está",
    "Back" to "Atrás",
    "Choose files" to "Elegir archivos",
    "Clear the list" to "Vaciar la lista",
    "Convert other files" to "Convertir otros archivos",
    "Convert photos and PDFs on {here}" to "Convertí fotos y PDFs en {here}",
    "Convert to" to "Convertir a",
    "Convert to {fmt}" to "Convertir a {fmt}",
    "Convert {files} to {fmt}" to "Convertir {files} a {fmt}",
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
    "Medium ({px} px)" to "Mediano ({px} px)",
    "More" to "Más",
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
    "Small ({px} px)" to "Chico ({px} px)",
    "Something went wrong while converting. Nothing was changed; try again." to "Algo falló al convertir. No se cambió nada; probá de nuevo.",
    "Stop" to "Parar",
    "This PDF has a password. Open it in a PDF app, save a copy without the password, and try that one." to "Este PDF tiene contraseña. Abrilo en una app de PDF, guardá una copia sin contraseña y probá con esa.",
    "Why your files stay here" to "Por qué tus archivos no salen de acá",
    "the folder you picked" to "la carpeta que elegiste",
    "this computer" to "esta computadora",
    "this phone" to "este teléfono",
    "1 file ready, {size}." to "1 archivo listo, {size}.",
    "{n} files ready, {size} in all." to "{n} archivos listos, {size} en total.",
    "{name} page {n}" to "{name} página {n}",
    "{q} (best, bigger files)" to "{q} (la mejor, archivos más pesados)",
    "{q} (good)" to "{q} (buena)",
    "{q} (smaller files)" to "{q} (archivos más livianos)",
    "Done" to "Listo",
    "Nothing was converted." to "No se convirtió nada.",
    "This file seems damaged: it couldn't be read." to "Este archivo parece dañado: no se pudo leer.",
    "Cambia can't convert this kind of file." to "Cambia no puede convertir este tipo de archivo.",
    "Cambia can't convert this kind of file: it will be left out" to "Cambia no puede convertir este tipo de archivo: queda afuera",
    "Already a PDF, so it isn't in the new PDF." to "Ya es un PDF, así que no va en el PDF nuevo.",
    "Too big to convert at this size. Try a smaller size." to "Es demasiado grande para este tamaño. Probá con un tamaño más chico.",
    "Too big to convert on {here}, even at the smallest size." to "Es demasiado grande para convertirlo en {here}, incluso en el tamaño más chico.",
    "Made smaller than you asked, so it fits in memory." to "Quedó más chico de lo que pediste, para que entre en la memoria.",
    "Has {n} of {all} pictures: you stopped." to "Tiene {n} de {all} imágenes: lo paraste.",
    "{n} of {all} pages made: you stopped." to "Se hicieron {n} de {all} páginas: lo paraste.",
    "{n} pages made: you stopped." to "Se hicieron {n} páginas: lo paraste.",
    "{kind} files can't be opened on {here}." to "Los archivos {kind} no se pueden abrir en {here}.",
    "{files} added for the next conversion." to "Se agregaron {files} para la próxima conversión.",
    "1 file couldn't be opened." to "1 archivo no se pudo abrir.",
    "{n} files couldn't be opened." to "{n} archivos no se pudieron abrir.",
    "Sort by name" to "Ordenar por nombre",
    "Change the save folder" to "Cambiar la carpeta donde se guarda",
    "Add photos" to "Agregar fotos",
    "Photos" to "Fotos",
    "Files" to "Archivos",
    "The PDF's pages go in this order. Move them with the arrows." to "Las páginas del PDF van en este orden. Movelas con las flechas.",
    "Already {fmt}: Cambia leaves out location details, and makes them smaller if you pick a size." to "Ya son {fmt}: Cambia saca los datos de ubicación, y las achica si elegís un tamaño.",
    "Source code" to "Código fuente",
    "Pictures to one PDF, PDF pages to pictures, JPG, PNG and WebP, smaller photos. Nothing is uploaded." to "Imágenes a un PDF, páginas de PDF a imágenes, JPG, PNG y WebP, fotos más livianas. No se sube nada.",
    "Choose photos" to "Elegir fotos",
    "In Files, press and hold to pick several." to "En Archivos, mantené apretado para elegir varios.",
    "Show your last converted files ({n})" to "Ver los últimos archivos convertidos ({n})",
    "Move {name} up" to "Subir {name}",
    "Move {name} down" to "Bajar {name}",
    "Page {page} of {pages}" to "Página {page} de {pages}",
    "File {file} of {files}" to "Archivo {file} de {files}",
    "Stopping…" to "Parando…",
    "You stopped the conversion." to "Paraste la conversión.",
    "You stopped: {files} not converted." to "Lo paraste: {files} sin convertir.",
    "Left out" to "Quedaron afuera",
    "Saved" to "Guardado",
    "Convert the rest" to "Convertir el resto",
    "Or share photos to Cambia from your gallery. Saved files go to Downloads/Cambia." to "O compartí fotos a Cambia desde tu galería. Lo que guardás va a Descargas/Cambia.",
    "Choose files, or drop them here." to "Elegí archivos, o soltalos acá.",
    "Use Cambia on your phone, or open the photo in the Photos app and use Save as." to "Usá Cambia en tu teléfono, o abrí la foto en la app Fotos y usá Guardar como.",
    "Open" to "Abrir",
    "Show folder" to "Ver carpeta",
    "Show in Files" to "Ver en Archivos",
    "Save here" to "Guardar acá",
    "Send feedback" to "Enviar comentarios",
    "Cambia feedback" to "Comentarios sobre Cambia",
    "What happened, or what would make it better?" to "¿Qué pasó, o qué la haría mejor?",
)
