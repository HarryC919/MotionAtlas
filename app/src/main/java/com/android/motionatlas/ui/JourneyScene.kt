package com.android.motionatlas.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import com.android.motionatlas.domain.TransportMode
import com.android.motionatlas.ui.theme.LocalDarkTheme

internal data class JourneySceneLayer(
    val color: Color,
    val pathData: String,
    val rotated: Boolean = false,
)

internal data class JourneySceneSpec(
    val celestialColor: Color,
    val celestialCenterX: Float,
    val celestialCenterY: Float,
    val celestialRadius: Float,
    val starColor: Color,
    val starRadius: Float,
    val stars: List<Pair<Float, Float>>,
    val rotationPivotX: Float,
    val rotationPivotY: Float,
    val rotationDegrees: Float,
    val layers: List<JourneySceneLayer>,
)

/** Shared 200 × 150 vector scene specification for both live Statistics and static Posters. */
internal fun journeySceneSpec(mode: TransportMode?, night: Boolean): JourneySceneSpec {
    val far = if (night) Color(0xFF406BB7) else Color(0xFF7EBBB9)
    val near = if (night) Color(0xFF24539D) else Color(0xFF358387)
    val base = if (night) Color(0xFF082959) else Color(0xFF145C66)
    val glass = Color(0xFF143D58)
    val white = Color(0xFFF4FBFF)
    val shade = Color(0xFFB5D5E7)
    val blue = Color(0xFF2587C9)
    val layers = buildList {
        fun layer(color: Color, path: String) {
            add(JourneySceneLayer(color, path, rotated = false))
        }
        fun aircraft(color: Color, path: String) {
            add(JourneySceneLayer(color, path, rotated = true))
        }
        when (mode) {
            TransportMode.ROAD -> {
                layer(far, "M0 132 Q55 48 115 78 T200 48 V150 H0Z")
                layer(near, "M0 137 Q65 74 124 92 T200 69 V150 H0Z")
                layer(base, "M0 150 Q100 92 200 99 V150Z")
                layer(far, "M22 150 Q94 106 200 105 V115 Q122 112 62 150Z")
                layer(white, "M76 120 V108 L90 102 L99 82 L132 76 L151 91 L170 94 L173 105Z")
                layer(glass, "M97 101 L103 86 L114 84 L116 98Z M120 83 L131 81 L145 93 L122 97Z")
                layer(glass, "M89 117 a8 8 0 1 0 16 0 a8 8 0 1 0 -16 0 M145 108 a8 8 0 1 0 16 0 a8 8 0 1 0 -16 0")
            }
            TransportMode.AIR -> {
                layer(far, "M0 133 Q7 105 39 113 Q48 81 78 100 Q98 81 116 106 Q137 120 149 101 Q173 77 200 86 V150 H0Z")
                layer(near, "M0 150 Q76 109 200 118 V150Z")
                layer(base, "M48 150 Q123 119 200 128 V150Z")
                // Paint the far nacelle first so the wing masks its lower edge.
                aircraft(white, "M89 61 L102 60 Q107 64 102 69 L88 68 Q84 64 89 61Z")
                aircraft(shade, "M82 76 L54 52 L43 49 L45 45 L60 47 L123 74Z")
                aircraft(shade, "M32 76 L16 65 H24 L53 76Z")
                // Swept fin and continuous fuselage.
                aircraft(white, "M31 77 L22 44 H32 Q35 44 37 47 L57 72 L65 76Z")
                aircraft(blue, "M27 49 H34 L48 68 L30 60Z")
                aircraft(white, "M18 76 Q30 71 62 70 H158 Q169 70 177 77 Q188 81 187 84 Q185 89 162 89 H68 Q48 88 18 78Z")
                aircraft(shade, "M27 79 Q53 84 75 85 H169 Q181 85 187 83 Q187 89 162 89 H68 Q48 88 27 79Z")
                // Wraparound cockpit glazing and a single passenger window line.
                aircraft(glass, "M162 74 H171 L178 79 L169 80 H162 Q159 77 162 74Z")
                aircraft(white, "M167 74 H168.5 L170 80 H168.5Z")
                for (x in 53..153 step 5) {
                    if (x == 83 || x == 128) continue
                    aircraft(glass, "M$x 76 h2.5 v3.4 h-2.5Z")
                }
                aircraft(white, "M39 77 L16 89 L25 91 L55 79Z")
                aircraft(shade, "M16 89 L25 91 L55 79 L46 84Z")
                // Near wing, upturned tip and underwing nacelle.
                aircraft(shade, "M84 81 H125 L72 111 Q62 115 51 111Z")
                aircraft(white, "M86 82 H121 L69 109 Q59 113 51 110 L48 100 Q55 109 61 105Z")
                aircraft(shade, "M102 92 L116 85 L118 96 H101Z")
                aircraft(white, "M99 91 Q116 87 123 91 Q128 98 123 105 Q111 107 99 102Z")
                aircraft(shade, "M99 99 Q108 103 123 102 V105 Q111 107 99 102Z")
                aircraft(glass, "M122 92 C127 92 127 104 122 104 C117 104 117 92 122 92Z")
            }
            TransportMode.WATER -> {
                layer(far, "M0 124 L47 91 L88 107 L139 86 L200 61 V150 H0Z")
                layer(near, "M0 127 Q42 110 98 119 T200 110 V150 H0Z")
                // The bridge and cabin extend below the deck line, behind the hull.
                layer(glass, "M107 69 V56 H110 V69Z M101 52 H117 V57 H101Z")
                layer(blue, "M69 91 L65 68 H79 L86 91Z")
                layer(glass, "M65 68 H79 L81 73 H66Z")
                layer(white, "M91 88 V68 H133 L143 88Z M86 65 H136 V70 H86Z")
                layer(glass, "M97 73 H107 V80 H97Z M111 73 H121 V80 H111Z M125 73 H132 L136 80 H125Z")
                layer(white, "M55 106 V84 H144 L156 106Z M51 83 H147 V87 H51Z")
                layer(glass, "M62 90 H75 V97 H62Z M79 90 H92 V97 H79Z M96 90 H109 V97 H96Z M113 90 H126 V97 H113Z M130 90 H142 L146 97 H130Z")
                layer(white, "M37 101 H132 L180 92 L158 126 H55Z")
                layer(blue, "M40 105 H133 L176 98 L172 104 L134 111 H44Z")
                layer(glass, "M46 114 H135 L170 108 L156 129 H56Z")
                layer(white, "M7 124 Q32 112 65 120 T132 122 Q158 126 186 109 Q177 124 157 131 H49Z")
                layer(base, "M0 137 Q28 118 74 126 T164 125 Q183 115 200 118 V150 H0Z")
                layer(far, "M47 139 Q75 127 110 136 T194 130 Q147 146 110 140 T47 139Z")
            }
            else -> {
                layer(far, "M0 136 L92 52 L120 76 L141 64 L158 75 L200 30 V150 H0Z")
                layer(near, "M0 142 L77 87 L99 97 L147 80 L168 94 L200 70 V150 H0Z")
                layer(base, "M0 150 L200 97 V150Z")
                if (mode == TransportMode.RAIL) {
                    layer(far, "M32 135 L200 103 V109 L174 114 V150 H164 V116 L109 126 V150 H99 V128 L32 140Z")
                    layer(white, "M200 69 L113 85 Q93 89 63 117 Q53 129 82 123 L200 100Z")
                    layer(glass, "M83 105 Q105 87 125 87 L115 99Z M125 92 L200 78 V86 L121 101Z")
                    layer(blue, "M64 116 L200 90 V95 L60 121Z")
                }
            }
        }
    }
    return JourneySceneSpec(
        celestialColor = if (night) Color(0xFFFFEBBE) else Color(0xFFFFBC67),
        celestialCenterX = 136f,
        celestialCenterY = 56f,
        celestialRadius = 30f,
        starColor = white,
        starRadius = 1.7f,
        stars = if (night) listOf(62f to 47f, 102f to 18f, 179f to 30f) else emptyList(),
        rotationPivotX = 105f,
        rotationPivotY = 79f,
        rotationDegrees = -18f,
        layers = layers,
    )
}

/** Decorative 200 × 150 landscapes. Cache vector paths at the panel's measured size. */
@Composable
internal fun JourneyScene(mode: TransportMode?, modifier: Modifier = Modifier) {
    val night = LocalDarkTheme.current
    Box(modifier.aspectRatio(4f / 3f).drawWithCache {
        val spec = journeySceneSpec(mode, night)
        val climb = Matrix().apply {
            translate(spec.rotationPivotX, spec.rotationPivotY)
            rotateZ(spec.rotationDegrees)
            translate(-spec.rotationPivotX, -spec.rotationPivotY)
        }
        val layers = spec.layers.map { entry ->
            val path = PathParser().parsePathString(entry.pathData).toPath().apply {
                if (entry.rotated) transform(climb)
            }
            entry.color to path
        }
        onDrawBehind {
            scale(size.width / 200f, pivot = Offset.Zero) {
                drawCircle(
                    spec.celestialColor,
                    spec.celestialRadius,
                    Offset(spec.celestialCenterX, spec.celestialCenterY),
                )
                for ((x, y) in spec.stars) {
                    drawCircle(spec.starColor, spec.starRadius, Offset(x, y))
                }
                layers.forEach { (color, path) -> drawPath(path, color) }
            }
        }
    })
}
