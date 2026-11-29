package com.jurisgames.cambia.desktop

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser

/** The window and taskbar mark (APP-RULE 281): the same two arrows as the phone icon, white on Cambia's blue. */
object AppIcon : Painter() {
    private val arrows = PathParser().parsePathString("M12,4V1L8,5l4,4V6c3.31,0 6,2.69 6,6 0,1.01 -0.25,1.97 -0.7,2.8l1.46,1.46C19.54,15.03 20,13.57 20,12c0,-4.42 -3.58,-8 -8,-8zm0,14c-3.31,0 -6,-2.69 -6,-6 0,-1.01 0.25,-1.97 0.7,-2.8L5.24,7.74C4.46,8.97 4,10.43 4,12c0,4.42 3.58,8 8,8v3l4,-4 -4,-4v3z").toPath()
    override val intrinsicSize = Size(64f, 64f)
    override fun DrawScope.onDraw() {
        drawRoundRect(Color(0xFF2F6F8F), cornerRadius = CornerRadius(size.minDimension * 0.22f))
        val s = size.minDimension / 24f * 0.7f
        translate(size.width * 0.15f, size.height * 0.15f) { scale(s, s, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawPath(arrows, Color.White) } }
    }
}
