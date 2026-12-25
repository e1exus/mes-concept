package mes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private val paths = mapOf(
    "down" to "M6 9l6 6 6-6",
    "‹" to "M15 6l-6 6 6 6", "›" to "M9 6l6 6-6 6", "×" to "M6 6l12 12M6 18L18 6",
    "+" to "M12 5v14M5 12h14", "edit" to "M4 16L17 3l4 4L8 20l-5 1zM14 6l4 4",
    "«" to "M3 4h18v16H3zM9 4v16M17 9l-3 3 3 3",
    "»" to "M3 4h18v16H3zM9 4v16M14 9l3 3-3 3",
    "plan" to "M8 2v4 M16 2v4 M5 4h14q2 0 2 2v14q0 2 -2 2h-14q-2 0 -2 -2v-14q0 -2 2 -2z M3 10h18 M8 14h.01 M12 14h.01 M16 14h.01 M8 18h.01 M12 18h.01 M16 18h.01",
    "orders" to "M9 2h6q1 0 1 1v2q0 1 -1 1h-6q-1 0 -1 -1v-2q0 -1 1 -1z M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2 M12 11h4 M12 16h4 M8 11h.01 M8 16h.01",
    "availability" to "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0 M12 6 12 12 16 14",
    "notices" to "M10.268 21a2 2 0 0 0 3.464 0 M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326",
    "employees" to "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2 M5 7a4 4 0 1 0 8 0a4 4 0 1 0 -8 0 M22 21v-2a4 4 0 0 0-3-3.87 M16 3.13a4 4 0 0 1 0 7.75",
    "accounts" to "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z",
    "history" to "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5 M12 7v5l4 2",
    "menu" to "M4 12L20 12 M4 6L20 6 M4 18L20 18",
)

@Composable
internal fun NavigationIcon(name: String, extent: Int = 20, color: androidx.compose.ui.graphics.Color = Ink) {
    val path = remember(name) { PathParser().parsePathString(paths[name] ?: paths.getValue("menu")).toPath() }
    Canvas(Modifier.size(extent.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
