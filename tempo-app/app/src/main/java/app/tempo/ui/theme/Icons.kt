package app.tempo.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The bottom-navigation icons from the design, as stroked 24×24 vectors. */
object TempoIcons {
    private fun icon(name: String, stroke: Float, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    pathData = addPathNodes(it),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = stroke,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    private val todayPaths = arrayOf(
        "M6 4h12a3 3 0 0 1 3 3v11a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3z",
        "M8 2v4M16 2v4M3 10h18",
    )
    private val weekPaths = arrayOf("M4 6h16M4 12h16M4 18h10")
    private val focusPaths = arrayOf("M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0z", "M12 7v5l3 2")
    private val subjectsPaths = arrayOf(
        "M4 19.5A2.5 2.5 0 0 1 6.5 17H20",
        "M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z",
    )
    private val rulesPaths = arrayOf("M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6")

    private val cache = HashMap<String, ImageVector>()

    fun get(id: String, selected: Boolean): ImageVector = cache.getOrPut("$id$selected") {
        val stroke = if (selected) 2.2f else 1.7f
        val paths = when (id) {
            "today" -> todayPaths
            "week" -> weekPaths
            "focus" -> focusPaths
            "subjects" -> subjectsPaths
            else -> rulesPaths
        }
        icon(id, stroke, *paths)
    }
}
