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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.personalaios.app.data.remote.CoachReportDto
import com.personalaios.app.ui.OsViewModel
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.Pill
import com.personalaios.app.ui.components.SectionLabel
import com.personalaios.app.ui.openUrl
import com.personalaios.app.ui.theme.OsColors

private fun typeLabel(type: String): String = when (type.uppercase()) {
    "MORNING_STRATEGY" -> "MORNING STRATEGY"
    "LIVE_RECALIBRATION" -> "LIVE RECALIBRATION"
    "EVENING_AUDIT" -> "EVENING TELEMETRY AUDIT"
    "WEEKLY_CEO" -> "WEEKLY CEO REVIEW"
    else -> type.replace('_', ' ').uppercase()
}

@Composable
fun CoachScreen(vm: OsViewModel) {
    val reports by vm.reports.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("AI Coach & Reports", style = MaterialTheme.typography.headlineSmall) }
        if (reports.isEmpty()) {
            item {
                OsCard {
                    Text("No reports yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "The Morning Strategy arrives at 04:30 and the Evening Audit at 23:15.",
                        color = OsColors.TextDim,
                    )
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
    OsCard(accent = report.type.equals("EVENING_AUDIT", ignoreCase = true)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Pill(typeLabel(report.type))
                Spacer(Modifier.height(6.dp))
                Text(report.title.ifBlank { typeLabel(report.type) }, style = MaterialTheme.typography.titleLarge)
                if (report.createdPkt.isNotBlank()) {
                    Text(report.createdPkt, color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                SectionLabel("Alignment")
                Text("${report.alignmentScore}", style = MaterialTheme.typography.headlineMedium, color = OsColors.VioletSoft)
            }
        }
        if (report.summary.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(report.summary)
        }
        if (report.driftBreakdown.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionLabel("Screen drift")
            Spacer(Modifier.height(6.dp))
            val max = report.driftBreakdown.maxOf { it.minutes }.coerceAtLeast(1)
            report.driftBreakdown.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(item.appName, modifier = Modifier.width(96.dp), maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(
                        progress = { item.minutes.toFloat() / max },
                        modifier = Modifier.weight(1f).height(6.dp),
                        color = OsColors.Bad, trackColor = OsColors.Outline,
                    )
                    Text("${item.minutes}m", modifier = Modifier.width(48.dp).padding(start = 8.dp), color = OsColors.TextDim)
                }
            }
        }
        if (report.frameworkInsight.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            SectionLabel("Framework insight")
            Spacer(Modifier.height(4.dp))
            Text(report.frameworkInsight)
            if (report.frameworkSource.isNotBlank()) {
                Text(report.frameworkSource, color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
            }
        }
        report.adjustments.forEach { adj ->
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = OsColors.Outline)
            Spacer(Modifier.height(10.dp))
            SectionLabel("Recommended rule adjustment")
            Spacer(Modifier.height(4.dp))
            Text(adj.text)
            Spacer(Modifier.height(8.dp))
            when (adj.status.uppercase()) {
                "ACCEPTED" -> Pill("APPLIED", OsColors.Good)
                "REJECTED" -> Pill("DISMISSED", OsColors.TextDim)
                else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { onDecide(adj.id, true) }, enabled = busy == null, modifier = Modifier.weight(1f)) { Text("Apply") }
                    OutlinedButton(onClick = { onDecide(adj.id, false) }, enabled = busy == null, modifier = Modifier.weight(1f)) { Text("Dismiss") }
                }
            }
        }
        if (report.fullUrl.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = { context.openUrl(report.fullUrl) }, contentPadding = PaddingValues(0.dp)) {
                Text("Preview / Open Full Link")
            }
        }
    }
}
