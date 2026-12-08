package com.jurisgames.cambia.ui

import java.net.URLEncoder

/**
 * "Send feedback" (APP-RULES item 41, every app has it in its main menu). Cambia never goes online (no INTERNET
 * permission, checkNoInternet), so unlike the other apps it can't post to feedback.jurisgames.com: it opens an email
 * draft to hello@jurisgames.com in the person's own email app instead. The draft carries the app's version and the
 * system release only; nothing about their files. When there is no email app, the source page (with its issues) opens.
 */
object Feedback {
    const val TO = "hello@jurisgames.com"
    const val ISSUES = "https://github.com/kleiders3010/cambia/issues"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** The mailto: link for the draft (app "cambia" for the feedback test; subject and body in the app's language). */
    fun mailto(version: String, system: String): String {
        val subject = tr("Cambia feedback")
        val body = tr("What happened, or what would make it better?") + "\n\n\n-- \nCambia $version, $system"
        return "mailto:$TO?subject=${enc(subject)}&body=${enc(body)}"
    }
}
