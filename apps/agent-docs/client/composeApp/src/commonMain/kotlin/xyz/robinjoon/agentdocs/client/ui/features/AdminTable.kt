package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.*
import xyz.robinjoon.agentdocs.client.ui.theme.*

import androidx.compose.ui.graphics.Color

internal expect fun adminDate(iso: String, time: Boolean = false): String

@Composable
internal fun AdminTable(
    titles: List<String>,
    weights: List<Float>,
    count: Int,
    cell: @Composable (Int, Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val mobile = maxWidth < 720.dp
        val compact = maxWidth < 900.dp
        AdminCard(0, 0) {
            if (!mobile) {
                Row(Modifier.fillMaxWidth()) {
                    titles.forEachIndexed { index, title ->
                        Text(title, Modifier.weight(weights[index]).padding(12.dp, 10.dp).heightIn(min = 19.dp).wrapContentHeight(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            repeat(count) { row ->
                if (!mobile || row > 0) HorizontalDivider(color = LocalStatusColors.current.line)
                if (mobile) {
                    Column(Modifier.padding(12.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        titles.forEachIndexed { col, title ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                if (col != 0) AdminHint(title, Modifier.padding(end = 12.dp))
                                cell(row, col)
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        titles.indices.forEach { col ->
                            val action = titles[col].isEmpty()
                            val inset = if (action && compact) 4.dp else 12.dp
                            Column(Modifier.weight(weights[col]).padding(inset, 10.dp)) { cell(row, col) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdminCell(text: String, color: Color = LocalContentColor.current, bold: Boolean = false) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
}
