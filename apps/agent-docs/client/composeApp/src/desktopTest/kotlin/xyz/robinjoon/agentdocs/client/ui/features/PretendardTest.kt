package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.assertTrue
import androidx.compose.material3.Text
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import xyz.robinjoon.agentdocs.client.ui.theme.AgentDocsTheme
import xyz.robinjoon.agentdocs.client.ui.theme.pretendardFontFamily

class PretendardTest {
    @Test
    fun webTypographyRendersKoreanWithBundledFont() {
        val scene = ImageComposeScene(640, 180, Density(1f), Dispatchers.Unconfined) {
            AgentDocsTheme {
                val font = pretendardFontFamily()
                val type = MaterialTheme.typography
                assertEquals(font, type.bodyLarge.fontFamily)
                assertEquals(16.sp, type.bodyLarge.fontSize)
                assertEquals(27.2.sp, type.bodyLarge.lineHeight)
                assertEquals(FontWeight.Normal, type.bodyLarge.fontWeight)
                assertEquals(23.2.sp, type.titleLarge.fontSize)
                assertEquals(30.16.sp, type.titleLarge.lineHeight)
                assertEquals(FontWeight.Bold, type.titleLarge.fontWeight)
                assertEquals(14.sp, type.bodyMedium.fontSize)
                assertEquals(22.4.sp, type.bodyMedium.lineHeight)
                Text("문서 제목과 본문", style = type.bodyLarge)
            }
        }
        try {
            assertNotNull(scene.render().encodeToData())
        } finally {
            scene.close()
        }
    }

    @Test
    fun regularAndBoldRenderDistinctGlyphs() {
        val widths = mutableMapOf<Int, Float>()
        val scene = ImageComposeScene(800, 96, Density(1f), Dispatchers.Unconfined) {
            AgentDocsTheme {
                Column {
                    for (weight in listOf(400, 700)) {
                        Text(
                            "문서의 마크다운과 이미지를 가져옵니다. Agent Docs 0123456789",
                            modifier = Modifier.height(48.dp),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = Color.Black, fontWeight = FontWeight(weight), lineHeight = 48.sp,
                            ),
                            onTextLayout = { widths[weight] = it.getLineRight(0) },
                        )
                    }
                }
            }
        }
        try {
            val pixels = checkNotNull(scene.render().encodeToData()).bytes
            val image = ImageIO.read(ByteArrayInputStream(pixels))
            fun ink(top: Int) = (top until top + 48).sumOf { y ->
                (0 until image.width).sumOf { x -> image.getRGB(x, y) ushr 24 }
            }
            println("widths=$widths ink=${ink(0)},${ink(48)}")
            assertTrue(ink(48) > ink(0))
            assertTrue(widths.getValue(400) != widths.getValue(700))
        } finally {
            scene.close()
        }
    }
}
