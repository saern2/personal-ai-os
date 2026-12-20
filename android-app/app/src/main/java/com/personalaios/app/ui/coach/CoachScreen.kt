package com.personalaios.app.ui.coach

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.data.remote.CoachReportDto
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.openUrl
import com.personalaios.app.ui.theme.OsColors

private fun reportName(type: String): String = when (type.uppercase()) {
    "MORNING_STRATEGY" -> "Morning Plan"
    "LIVE_RECALIBRATION" -> "Live Update"
    "EVENING_AUDIT" -> "Evening Review"
    "WEEKLY_CEO" -> "Weekly Review"
    else -> "Coach Note"
}

/** The Coach tab: short cards. Score, key takeaway, one suggested change. The detail lives in the full report. */
@Composable
fun CoachScreen(vm: OsViewModel) {
    val reports by vm.reports.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Text("Coach", style = MaterialTheme.typography.headlineSmall) }
        if (reports.isEmpty()) {
            item {
                OsCard {
                    Text("Nothing yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("Your morning plan arrives at 4:30 AM and your evening review at 11:15 PM.", color = OsColors.TextDim)
                }
            }
        }
        items(reports, key = { it.id }) { report ->
            ReportCard(report, busy, onDecide = { adj, accept -> vm.decide(report.id, adj, accept) })
        }
    }
}

@Composable
private fun ReportCard(report: CoachReportDto, busy: String?, onDecide: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val suggestion = report.adjustments.firstOrNull { it.status.equals("PENDING", ignoreCase = true) }
    OsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(reportName(report.type), Modifier.weight(1f))
            Text("Daily Score ${report.alignmentScore}", color = OsColors.VioletSoft, style = MaterialTheme.typography.labelLarge)
        }
        if (report.summary.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(report.summary, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (suggestion != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Try: ${suggestion.text}", color = OsColors.TextDim,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onDecide(suggestion.id, true) }, enabled = busy == null, modifier = Modifier.weight(1f)) { Text("Apply") }
                OutlinedButton(onClick = { onDecide(suggestion.id, false) }, enabled = busy == null, modifier = Modifier.weight(1f)) { Text("Skip") }
            }
        }
        if (report.fullUrl.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { context.openUrl(report.fullUrl) }, contentPadding = PaddingValues(0.dp)) { Text("Open Full Report") }
        }
    }
}
