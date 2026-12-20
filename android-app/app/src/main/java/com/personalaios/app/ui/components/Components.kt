package com.personalaios.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.personalaios.app.ui.theme.OsColors
import com.personalaios.app.util.Pkt
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@Composable
fun OsCard(
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (accent) OsColors.PanelHigh else OsColors.Panel,
        border = BorderStroke(1.dp, if (accent) OsColors.Violet.copy(alpha = 0.6f) else OsColors.Outline),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = OsColors.TextDim, modifier = modifier)
}

@Composable
fun Pill(text: String, color: Color = OsColors.Violet, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Current PKT time, re-emitted every [periodMs] so countdowns stay live. */
@Composable
fun rememberPktNow(periodMs: Long = 10_000L): LocalDateTime {
    val now by produceState(initialValue = Pkt.now(), periodMs) {
        while (true) {
            value = Pkt.now()
            delay(periodMs)
        }
    }
    return now
}

/** A small, low-emphasis action pill for secondary actions. */
@Composable
fun QuietChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = OsColors.PanelHigh,
        contentColor = if (enabled) OsColors.VioletSoft else OsColors.TextDim,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
    }
}
