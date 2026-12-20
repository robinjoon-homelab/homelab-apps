package xyz.robinjoon.agentdocs.client.ui.theme

import agent_docs_client.composeapp.generated.resources.Res
import agent_docs_client.composeapp.generated.resources.pretendard_variable
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import org.jetbrains.compose.resources.Font

@Composable
fun pretendardFontFamily(): FontFamily = FontFamily(
    *listOf(400, 500, 600, 700, 800).map { weight ->
        Font(
            Res.font.pretendard_variable,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
        )
    }.toTypedArray(),
)
