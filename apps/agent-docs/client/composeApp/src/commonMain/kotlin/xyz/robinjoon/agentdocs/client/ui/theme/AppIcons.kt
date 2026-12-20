package xyz.robinjoon.agentdocs.client.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/*
 * Icons built in code, because the app avoids the large icons extension library: the web's set first, then
 * Material outlines (Apache 2.0) for the few the web lacks. Each icon is created once on first use.
 */
object AppIcons {
    // The web's own icon set (frontend common/Icon.tsx), so the shell and documents carry the same glyphs.
    val Search by icon("M11 4a7 7 0 1 0 4.4 12.4l4.1 4.1 1.4-1.4-4.1-4.1A7 7 0 0 0 11 4Zm0 2a5 5 0 1 1 0 10 5 5 0 0 1 0-10Z")
    val Inbox by icon("M4 4h16l1 10v6H3v-6L4 4Zm1.8 2-.7 7H9l1 2h4l1-2h3.9l-.7-7H5.8Z")
    val Settings by icon("M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8Zm8.4 5.5-.1-3 2-1.6-2-3.4-2.4.8-2.4-1.5L15 2h-4l-.5 2.8-2.4 1.5-2.4-.8-2 3.4 2 1.6-.1 3-2 1.6 2 3.4 2.4-.8 2.4 1.5L11 22h4l.5-2.8 2.4-1.5 2.4.8 2-3.4-1.9-1.6Z")
    val Add by icon("M11 5h2v6h6v2h-6v6h-2v-6H5v-2h6V5Z")
    val History by icon("M13 3a9 9 0 0 0-9 9H1l4 4 4-4H6a7 7 0 1 1 2 4.9l-1.4 1.4A9 9 0 1 0 13 3Zm-1 5v5l4.2 2.5.8-1.3-3.5-2.1V8H12Z")
    val Comment by icon("M4 4h16v12H8l-4 4V4Zm2 2v9.2L7.2 14H18V6H6Z")
    val Link by icon("M10.6 13.4a1 1 0 0 0 1.4 0l4-4a3 3 0 0 0-4.2-4.2l-1.5 1.5 1.4 1.4 1.5-1.5a1 1 0 0 1 1.4 1.4l-4 4a1 1 0 0 0 0 1.4Zm2.8-2.8a1 1 0 0 0-1.4 0l-4 4a3 3 0 1 0 4.2 4.2l1.5-1.5-1.4-1.4-1.5 1.5a1 1 0 0 1-1.4-1.4l4-4a1 1 0 0 0 0-1.4Z")
    val Menu by icon("M3 6h18v2H3V6Zm0 5h18v2H3v-2Zm0 5h18v2H3v-2Z")
    val ExpandMore by icon("m7 9 5 5 5-5H7Z")
    val ChevronRight by icon("m9 7 5 5-5 5V7Z")
    val Close by icon("m6.4 5 5.6 5.6L17.6 5 19 6.4 13.4 12l5.6 5.6-1.4 1.4-5.6-5.6L6.4 19 5 17.6l5.6-5.6L5 6.4 6.4 5Z")
    val Drag by icon("M9 5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3Zm6 0a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3ZM9 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3Zm6 0a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3ZM9 16a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3Zm6 0a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3Z")
    val Trash by icon("M9 3h6l1 2h4v2H4V5h4l1-2Zm-3 6h12l-1 12H7L6 9Zm3 2v8h2v-8H9Zm4 0v8h2v-8h-2Z")
    val Agent by icon("M12 2 9.5 7H4l4.5 3.5L7 16l5-3 5 3-1.5-5.5L20 7h-5.5L12 2Zm-7 17h14v2H5v-2Z")
    val Sidebar by icon("M3 4h18v16H3V4Zm2 2v12h4V6H5Zm6 0v12h8V6h-8Z")
    val Check by icon("m9.5 16.2-4.2-4.2-1.4 1.4 5.6 5.6L20.5 8 19 6.6l-9.5 9.6Z")
    val Warning by icon("M12 2 1 21h22L12 2Zm0 4.5 7.5 12.5h-15L12 6.5ZM11 10v4h2v-4h-2Zm0 5v2h2v-2h-2Z")
    val Home by icon("M12 3 2 11h3v9h6v-6h2v6h6v-9h3L12 3Z")
    val Document by icon("M6 2h8l5 5v15H6V2Zm7 1.5V8h4.5L13 3.5ZM8 12v2h8v-2H8Zm0 4v2h8v-2H8Z")
    val Folder by icon("M3 5h7l2 2h9v12H3V5Z")
    val Image by icon("M3 4h18v16H3V4Zm2 2v9.6l3.5-3.5 3 3 4-4L19 14.6V6H5Zm4 1.5a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3Z")
    val Moon by icon("M11 2a10 10 0 1 0 11 11A8 8 0 0 1 11 2Zm-3 3A10 10 0 0 0 19 16 8 8 0 1 1 8 5Z")
    val Sun by icon("M12 7a5 5 0 1 0 0 10 5 5 0 0 0 0-10Zm0 2a3 3 0 1 1 0 6 3 3 0 0 1 0-6Zm-1-8h2v4h-2Zm0 18h2v4h-2ZM1 11h4v2H1Zm18 0h4v2h-4ZM3.5 5l1.4-1.4 2.8 2.8-1.4 1.4Zm12.8 12.8 1.4-1.4 2.8 2.8-1.4 1.4ZM3.5 19l2.8-2.8 1.4 1.4-2.8 2.8ZM16.3 6.3l2.8-2.8 1.4 1.4-2.8 2.8Z")
    val Minus by icon("M5 11h14v2H5v-2Z")
    val Edit by icon("M4 16.5V20h3.5L18 9.5 14.5 6 4 16.5Zm11.9-11.9 3.5 3.5 1.3-1.3a1 1 0 0 0 0-1.4l-2.1-2.1a1 1 0 0 0-1.4 0l-1.3 1.3Z")
    val More by icon("M6 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3Zm6 0a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3Zm6 0a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3Z")

    // Icons the web has no glyph for.
    val Back by icon("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z")
    // Chevrons for the browser-style history buttons, as in Safari's toolbar.
    val HistoryBack by icon("M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z")
    val HistoryForward by icon("M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z")
    val Star by icon("M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z")
    val StarOutline by icon(
        "M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24z" +
            "M12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z",
    )
    val Account by icon(
        "M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zM12,14c-2.67,0 -8,1.34 -8,4v2h16v-2" +
            "c0,-2.66 -5.33,-4 -8,-4z",
    )
    val Refresh by icon(
        "M17.65,6.35C16.2,4.9 14.21,4 12,4c-4.42,0 -7.99,3.58 -7.99,8s3.57,8 7.99,8c3.73,0 6.84,-2.55 7.73,-6" +
            "h-2.08c-0.82,2.33 -3.04,4 -5.65,4 -3.31,0 -6,-2.69 -6,-6s2.69,-6 6,-6c1.66,0 3.14,0.69 4.22,1.78" +
            "L13,11h7V4l-2.35,2.35z",
    )
    val Visibility by icon(
        "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5z" +
            "M12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9c-1.66,0 -3,1.34 -3,3" +
            "s1.34,3 3,3 3,-1.34 3,-3 -1.34,-3 -3,-3z",
    )
    val Logout by icon(
        "M17,7l-1.41,1.41L18.17,11H8v2h10.17l-2.58,2.58L17,17l5,-5zM4,5h8V3H4c-1.1,0 -2,0.9 -2,2v14" +
            "c0,1.1 0.9,2 2,2h8v-2H4V5z",
    )
    val OpenInNew by icon(
        "M19,19H5V5h7V3H5c-1.11,0 -2,0.9 -2,2v14c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2v-7h-2v7z" +
            "M14,3v2h3.59l-9.83,9.83 1.41,1.41L19,6.41V10h2V3h-7z",
    )
    val Copy by icon(
        "M16,1H4c-1.1,0 -2,0.9 -2,2v14h2V3h12V1zM19,5H8c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11" +
            "c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2zM19,21H8V7h11v14z",
    )
    val Send by icon("M2.01,21L23,12 2.01,3 2,10l15,2 -15,2z")
    val Restore by icon(
        "M13,3c-4.97,0 -9,4.03 -9,9H1l3.89,3.89 0.07,0.14L9,12H6c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7" +
            "c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9z",
    )
    val Tune by icon(
        "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10z" +
            "M15,9h2V7h4V5h-4V3h-2v6z",
    )
    val Contrast by icon(
        "M12,22c5.52,0 10,-4.48 10,-10S17.52,2 12,2 2,6.48 2,12s4.48,10 10,10zM13,4.07c3.94,0.49 7,3.85 7,7.93" +
            "s-3.05,7.44 -7,7.93V4.07z",
    )
    val GitHub by icon16(
        "M8,0C3.58,0 0,3.58 0,8c0,3.54 2.29,6.53 5.47,7.59 0.4,0.07 0.55,-0.17 0.55,-0.38 0,-0.19 -0.01,-0.82 -0.01,-1.49 -2.01,0.37 -2.53,-0.49 -2.69,-0.94 -0.09,-0.23 -0.48,-0.94 -0.82,-1.13 -0.28,-0.15 -0.68,-0.52 -0.01,-0.53 0.63,-0.01 1.08,0.58 1.23,0.82 0.72,1.21 1.87,0.87 2.33,0.66 0.07,-0.52 0.28,-0.87 0.51,-1.07 -1.78,-0.2 -3.64,-0.89 -3.64,-3.95 0,-0.87 0.31,-1.59 0.82,-2.15 -0.08,-0.2 -0.36,-1.02 0.08,-2.12 0,0 0.67,-0.21 2.2,0.82 0.64,-0.18 1.32,-0.27 2,-0.27 0.68,0 1.36,0.09 2,0.27 1.53,-1.04 2.2,-0.82 2.2,-0.82 0.44,1.1 0.16,1.92 0.08,2.12 0.51,0.56 0.82,1.27 0.82,2.15 0,3.07 -1.87,3.75 -3.65,3.95 0.29,0.25 0.54,0.73 0.54,1.48 0,1.07 -0.01,1.93 -0.01,2.2 0,0.21 0.15,0.46 0.55,0.38A8.01,8.01 0,0 0,16 8c0,-4.42 -3.58,-8 -8,-8z",
    )
}

/** The GitHub mark, drawn on its own 16 unit grid. */
private fun icon16(path: String) = lazy {
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 16f, viewportHeight = 16f)
        .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
        .build()
}

private fun icon(path: String) = lazy {
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
        .build()
}
