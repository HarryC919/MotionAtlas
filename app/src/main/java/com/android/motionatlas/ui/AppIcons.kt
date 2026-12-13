package com.android.motionatlas.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.android.motionatlas.domain.TransportMode
import kotlin.math.cos
import kotlin.math.sin

internal object AppIcons {
    val live by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Live") {
            outlinePath { moveTo(3f, 19f); curveTo(3f, 8f, 21f, 8f, 21f, 19f) }
            outlinePath { moveTo(12f, 15f); lineTo(17f, 10f) }
            outlinePath { moveTo(11f, 19f); lineTo(13f, 19f) }
        }
    }
    val atlas by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Atlas") {
            outlinePath {
                moveTo(3f, 5f); lineTo(9f, 3f); lineTo(15f, 5f); lineTo(21f, 3f)
                lineTo(21f, 19f); lineTo(15f, 21f); lineTo(9f, 19f); lineTo(3f, 21f); close()
            }
            outlinePath { moveTo(9f, 3f); lineTo(9f, 19f); moveTo(15f, 5f); lineTo(15f, 21f) }
        }
    }
    val journeys by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Journeys") {
            outlinePath { moveTo(6f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); lineTo(6f, 20f); close() }
            outlinePath { moveTo(9f, 8f); lineTo(15f, 8f); moveTo(9f, 12f); lineTo(15f, 12f); moveTo(9f, 16f); lineTo(13f, 16f) }
            outlinePath { moveTo(3f, 7f); lineTo(3f, 17f) }
        }
    }
    val statistics by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Statistics") {
            outlinePath { moveTo(4f, 20f); lineTo(20f, 20f) }
            outlinePath { moveTo(6f, 16f); lineTo(6f, 11f); moveTo(12f, 16f); lineTo(12f, 5f); moveTo(18f, 16f); lineTo(18f, 8f) }
        }
    }
    val settings by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Settings") {
            outlinePath { gear(teeth = 8, outerRadius = 9.6f, innerRadius = 7.2f) }
            outlinePath { oval(Rect(9f, 9f, 15f, 15f)) }
        }
    }
    val back by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Back") { outlinePath { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f) } }
    }
    val chevronRight by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Open") { outlinePath { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) } }
    }
    val road by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Road") {
            outlinePath { moveTo(8f, 3f); lineTo(4f, 21f); moveTo(16f, 3f); lineTo(20f, 21f) }
            outlinePath { moveTo(12f, 4f); lineTo(12f, 7f); moveTo(12f, 10f); lineTo(12f, 14f); moveTo(12f, 17f); lineTo(12f, 20f) }
        }
    }
    val rail by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Rail") {
            outlinePath { moveTo(6f, 17f); lineTo(6f, 6f); lineTo(8f, 3f); lineTo(16f, 3f); lineTo(18f, 6f); lineTo(18f, 17f); close() }
            outlinePath { moveTo(6f, 11f); lineTo(18f, 11f); moveTo(9f, 17f); lineTo(7f, 21f); moveTo(15f, 17f); lineTo(17f, 21f) }
            outlinePath { moveTo(9f, 14f); lineTo(10f, 14f); moveTo(14f, 14f); lineTo(15f, 14f) }
        }
    }
    val air by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Air") {
            outlinePath {
                moveTo(12f, 3f); lineTo(14f, 9f); lineTo(21f, 12f); lineTo(21f, 14f)
                lineTo(14f, 13f); lineTo(14f, 18f); lineTo(17f, 20f); lineTo(17f, 21f)
                lineTo(12f, 20f); lineTo(7f, 21f); lineTo(7f, 20f); lineTo(10f, 18f)
                lineTo(10f, 13f); lineTo(3f, 14f); lineTo(3f, 12f); lineTo(10f, 9f); close()
            }
        }
    }
    val water by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Water") {
            outlinePath { moveTo(4f, 13f); lineTo(20f, 13f); lineTo(17f, 18f); lineTo(7f, 18f); close() }
            outlinePath { moveTo(8f, 13f); lineTo(10f, 7f); lineTo(16f, 7f); lineTo(17f, 13f); moveTo(12f, 7f); lineTo(12f, 3f) }
            outlinePath { moveTo(3f, 21f); lineTo(6f, 20f); lineTo(9f, 21f); lineTo(12f, 20f); lineTo(15f, 21f); lineTo(18f, 20f); lineTo(21f, 21f) }
        }
    }
    val location by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Location") {
            outlinePath { moveTo(12f, 22f); lineTo(6f, 14f); lineTo(5f, 10f); lineTo(6f, 6f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(18f, 6f); lineTo(19f, 10f); lineTo(18f, 14f); close() }
            outlinePath { oval(Rect(9f, 7f, 15f, 13f)) }
        }
    }
    val warning by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Warning") {
            outlinePath { moveTo(12f, 3f); lineTo(22f, 20f); lineTo(2f, 20f); close() }
            outlinePath { moveTo(12f, 9f); lineTo(12f, 14f); moveTo(12f, 17f); lineTo(12.1f, 17f) }
        }
    }
    val success by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Success") {
            outlinePath { oval(Rect(3f, 3f, 21f, 21f)) }
            outlinePath { moveTo(7f, 12f); lineTo(10f, 15f); lineTo(17f, 8f) }
        }
    }
    val info by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Info") {
            outlinePath { oval(Rect(3f, 3f, 21f, 21f)) }
            outlinePath { moveTo(12f, 11f); lineTo(12f, 16.5f); moveTo(12f, 7.5f); lineTo(12.1f, 7.5f) }
        }
    }
    val dropdown by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Expand") { outlinePath { moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f) } }
    }
    val edit by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Edit") {
            outlinePath { moveTo(4f, 20f); lineTo(4f, 16f); lineTo(15f, 5f); lineTo(19f, 9f); lineTo(8f, 20f); close() }
            outlinePath { moveTo(13f, 7f); lineTo(17f, 11f) }
        }
    }
    val dataGrid by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Data") {
            outlinePath { moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close() }
            outlinePath { moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close() }
            outlinePath { moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close() }
            outlinePath { moveTo(14f, 14f); lineTo(20f, 14f); lineTo(20f, 20f); lineTo(14f, 20f); close() }
        }
    }
    val myLocation by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Recenter") {
            outlinePath { oval(Rect(6f, 6f, 18f, 18f)) }
            outlinePath { oval(Rect(10.5f, 10.5f, 13.5f, 13.5f)) }
            outlinePath { moveTo(12f, 2f); lineTo(12f, 5f); moveTo(12f, 19f); lineTo(12f, 22f) }
            outlinePath { moveTo(2f, 12f); lineTo(5f, 12f); moveTo(19f, 12f); lineTo(22f, 12f) }
        }
    }
    val check by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Selected") { outlinePath { moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7.5f) } }
    }
    val play by lazy(LazyThreadSafetyMode.NONE) {
        filledIcon("Start") {
            moveTo(8f, 5.5f)
            lineTo(19f, 12f)
            lineTo(8f, 18.5f)
            close()
        }
    }
    val pause by lazy(LazyThreadSafetyMode.NONE) {
        filledIcon("Pause") {
            moveTo(6.5f, 5.5f); lineTo(10.5f, 5.5f); lineTo(10.5f, 18.5f); lineTo(6.5f, 18.5f); close()
            moveTo(13.5f, 5.5f); lineTo(17.5f, 5.5f); lineTo(17.5f, 18.5f); lineTo(13.5f, 18.5f); close()
        }
    }
    val stop by lazy(LazyThreadSafetyMode.NONE) {
        filledIcon("Stop") {
            moveTo(6.5f, 6.5f); lineTo(17.5f, 6.5f); lineTo(17.5f, 17.5f); lineTo(6.5f, 17.5f); close()
        }
    }
    val fullscreenEnter by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Fullscreen") {
            outlinePath { moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f) }
            outlinePath { moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f) }
            outlinePath { moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f) }
            outlinePath { moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f) }
        }
    }
    val fullscreenExit by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("ExitFullscreen") {
            outlinePath { moveTo(9f, 4f); lineTo(9f, 9f); lineTo(4f, 9f) }
            outlinePath { moveTo(20f, 9f); lineTo(15f, 9f); lineTo(15f, 4f) }
            outlinePath { moveTo(15f, 20f); lineTo(15f, 15f); lineTo(20f, 15f) }
            outlinePath { moveTo(4f, 15f); lineTo(9f, 15f); lineTo(9f, 20f) }
        }
    }
    val share by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Share") {
            outlinePath { oval(Rect(15f, 3f, 20f, 8f)) }
            outlinePath { oval(Rect(4f, 9.5f, 9f, 14.5f)) }
            outlinePath { oval(Rect(15f, 16f, 20f, 21f)) }
            outlinePath { moveTo(8.7f, 10.8f); lineTo(15.3f, 6.7f) }
            outlinePath { moveTo(8.7f, 13.2f); lineTo(15.3f, 17.3f) }
        }
    }
    val download by lazy(LazyThreadSafetyMode.NONE) {
        outlinedIcon("Save") {
            outlinePath { moveTo(12f, 4f); lineTo(12f, 15f) }
            outlinePath { moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f) }
            outlinePath { moveTo(4f, 19f); lineTo(20f, 19f) }
        }
    }
}

private fun outlinedIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

private fun filledIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black), pathBuilder = block)
    }.build()

internal fun TransportMode.icon(): ImageVector = when (this) {
    TransportMode.ROAD -> AppIcons.road
    TransportMode.RAIL -> AppIcons.rail
    TransportMode.AIR -> AppIcons.air
    TransportMode.WATER -> AppIcons.water
}

private fun PathBuilder.oval(bounds: Rect) {
    val controlX = bounds.width * 0.5522848f / 2f
    val controlY = bounds.height * 0.5522848f / 2f
    val centerX = bounds.center.x
    val centerY = bounds.center.y
    moveTo(centerX, bounds.top)
    curveTo(centerX + controlX, bounds.top, bounds.right, centerY - controlY, bounds.right, centerY)
    curveTo(bounds.right, centerY + controlY, centerX + controlX, bounds.bottom, centerX, bounds.bottom)
    curveTo(centerX - controlX, bounds.bottom, bounds.left, centerY + controlY, bounds.left, centerY)
    curveTo(bounds.left, centerY - controlY, centerX - controlX, bounds.top, centerX, bounds.top)
    close()
}

/** A toothed wheel centred in the 24-unit box, the familiar settings symbol. */
private fun PathBuilder.gear(teeth: Int, outerRadius: Float, innerRadius: Float) {
    fun point(radius: Float, degrees: Double): Pair<Float, Float> {
        val radians = Math.toRadians(degrees)
        return (12f + radius * cos(radians).toFloat()) to (12f + radius * sin(radians).toFloat())
    }
    val step = 360.0 / teeth
    for (tooth in 0 until teeth) {
        val middle = tooth * step - 90.0
        val corners = listOf(
            point(innerRadius, middle - step * 0.3),
            point(outerRadius, middle - step * 0.18),
            point(outerRadius, middle + step * 0.18),
            point(innerRadius, middle + step * 0.3),
        )
        corners.forEachIndexed { index, (x, y) -> if (tooth == 0 && index == 0) moveTo(x, y) else lineTo(x, y) }
    }
    close()
}

private fun ImageVector.Builder.outlinePath(block: PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}
