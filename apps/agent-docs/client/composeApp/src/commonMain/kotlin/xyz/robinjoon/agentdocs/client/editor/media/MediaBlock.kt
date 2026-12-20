package xyz.robinjoon.agentdocs.client.editor.media

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import xyz.robinjoon.agentdocs.client.editor.*

internal expect fun decodeMedia(bytes: ByteArray): ImageBitmap
internal fun JsonObject.field(key: String) = (get(key) as? JsonPrimitive)?.content.orEmpty()

@Composable
fun MediaBlock(block: EditorBlock, modifier: Modifier = Modifier, onChange: ((EditorBlock) -> Unit)? = null) {
    val session = CurrentMedia.current
    val data = remember(block) {
        // Malformed block JSON (SerializationException is an IllegalArgumentException) or a non-object body.
        try { block.mediaFields() } catch (_: IllegalArgumentException) { null }
    }
    if (data == null) {
        Text("첨부를 불러올 수 없습니다.", modifier)
        return
    }
    val drawing = block.type == "drawing"
    val asset = data.field(if (drawing) "svgAssetId" else "assetId")
    val alt = data.field("alt")
    val caption = data.field("caption")
    // Without a media session (a standalone editor) the document's own editability decides.
    val edit = onChange?.takeIf { session == null || session.document.canEdit }
    var open by remember(block.id, asset) { mutableStateOf(false) }
    Column(modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (session == null) {
            MediaStandIn(alt, drawing, caption == "mockup", edit != null)
        } else if (!drawing && caption == "mockup") {
            MediaMockup(session, asset, block, edit)
        } else {
            MediaPicture(session, asset, alt, drawing, edit != null)
        }
        if (edit != null) {
            MediaField(alt, "대체 텍스트: 이미지가 보여 주는 내용") { edit(block.changeMedia("alt" to it)) }
            if (drawing && session != null) {
                if (wideDrawing()) {
                    TextButton(onClick = { open = true }) { Text("편집") }
                } else {
                    Text("손그림 편집은 넓은 화면에서 할 수 있습니다.", fontSize = 13.sp)
                }
                if (open) MediaDrawing(session, block, data, { open = false }, edit)
            } else if (!drawing && caption != "mockup") {
                MediaField(caption, "캡션") { edit(block.changeMedia("caption" to it)) }
            }
        } else {
            if (caption.isNotBlank() && caption != "mockup") {
                Text(caption, Modifier.align(Alignment.CenterHorizontally), fontSize = 13.sp)
            }
            if (alt.isNotBlank()) Text("대체 텍스트   $alt", fontSize = 12.5.sp)
        }
    }
}

@Composable
internal fun MediaField(value: String, hint: String, update: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value, { if (it.length <= 500 && '\n' !in it && '\r' !in it) update(it) },
        Modifier.fillMaxWidth().heightIn(min = 28.dp).border(1.dp, colors.outlineVariant, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        singleLine = true,
        textStyle = TextStyle(color = colors.onSurface, fontSize = 13.sp, lineHeight = 21.sp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, fontSize = 13.sp, lineHeight = 21.sp, color = colors.onSurfaceVariant)
                inner()
            }
        },
    )
}

/**
 * The picture's place when no media session can load it: a sunken box with the alt text or the kind,
 * and the missing alt text badge while editing, so alt text can still be reviewed and fixed.
 */
@Composable
private fun MediaStandIn(alt: String, drawing: Boolean, mockup: Boolean, editable: Boolean) {
    val label = alt.ifBlank { if (drawing) "손그림" else if (mockup) "시안" else "이미지" }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (editable && alt.isBlank()) AltMissing(Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun AltMissing(modifier: Modifier) {
    Text(
        "대체 텍스트 없음",
        modifier.padding(8.dp).background(MaterialTheme.colorScheme.tertiaryContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.onTertiaryContainer, fontSize = 12.sp,
    )
}

@Composable
private fun MediaPicture(session: MediaSession, asset: String, alt: String, drawing: Boolean, editable: Boolean) {
    if (!drawing && session.awaitingSave(asset)) {
        Text("문서 저장 후 이미지를 불러옵니다.", fontSize = 13.sp)
        return
    }
    var bitmap by remember(asset) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(asset) { mutableStateOf(false) }
    var retry by remember(asset) { mutableIntStateOf(0) }
    LaunchedEffect(asset, retry) {
        failed = false
        try {
            val bytes = session.bytes(asset)
            bitmap = withContext(Dispatchers.Default) { decodeMedia(bytes) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    Box {
        val image = bitmap
        when {
            failed -> TextButton(onClick = { retry++ }) {
                Text(if (drawing) "그림을 불러오지 못했습니다. 다시 시도" else "이미지를 불러오지 못했습니다. 다시 시도")
            }
            image == null -> Text("불러오는 중…", fontSize = 13.sp)
            else -> Image(
                image, alt,
                Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                    session.download(asset, if (drawing) "drawing.svg" else "image")
                },
            )
        }
        if (editable && alt.isBlank() && image != null) AltMissing(Modifier.align(Alignment.TopEnd))
    }
}
