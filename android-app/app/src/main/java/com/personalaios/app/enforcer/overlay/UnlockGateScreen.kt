package com.personalaios.app.enforcer.overlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalaios.app.enforcer.AnswerValidator
import com.personalaios.app.enforcer.GateController
import com.personalaios.app.enforcer.GateController.Phase
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.Pill
import com.personalaios.app.ui.theme.OsColors

@Composable
fun UnlockGateScreen(gate: GateController) {
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Pill(if (gate.isTest) "EMERGENCY UNLOCK · TEST RUN" else "EMERGENCY UNLOCK", OsColors.Bad)
        Text("5 questions before ${gate.appName}", style = MaterialTheme.typography.headlineSmall)
        when (gate.phase) {
            Phase.FORM -> GateForm(gate)
            Phase.EVALUATING -> Waiting("Your coach is reading your answers…")
            Phase.APPROVED -> Approved(gate)
            Phase.CHALLENGED -> Challenged(gate)
            Phase.OFFLINE_WAIT -> OfflineWait(gate)
            Phase.OFFLINE_READY -> OfflineReady(gate)
        }
    }
}

@Composable
private fun Question(number: Int, title: String, content: @Composable () -> Unit) {
    OsCard {
        Text("Q$number", style = MaterialTheme.typography.labelSmall, color = OsColors.Violet)
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun GateForm(gate: GateController) {
    val a = gate.answers
    Question(1, "What single, specific task will you do inside ${gate.appName}?") {
        OutlinedTextField(
            value = a.task,
            onValueChange = { gate.answers = a.copy(task = it.take(200)) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("e.g. Reply to Ahmed's client message about the invoice") },
            supportingText = { Text("At least ${AnswerValidator.MIN_TASK_CHARS} characters. No \"check\", \"quick\" or \"bored\".") },
            minLines = 2,
        )
    }
    Question(2, "Which is this, honestly?") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                'A' to "A · Advances today's #1 quota",
                'B' to "B · Genuine time-sensitive obligation",
                'C' to "C · Impulse / dopamine craving",
            ).forEach { (key, label) ->
                FilterChip(
                    selected = a.category == key,
                    onClick = { gate.answers = a.copy(category = key) },
                    label = { Text(label) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    val left = gate.minutesLeftInBlock()
    val context = buildString {
        if (left != null) append("$left min left in this block. ")
        gate.laggingQuota?.let { append("$it still open. ") }
    }
    Question(3, "${context}What concrete harm happens if you wait until ${gate.blockEndPkt}?") {
        OutlinedTextField(
            value = a.delayCost,
            onValueChange = { gate.answers = a.copy(delayCost = it.take(300)) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Name the real cost, or admit there is none") },
            minLines = 2,
        )
    }
    Question(4, "Exact time-box and exact stop signal") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnswerValidator.ALLOWED_MINUTES.forEach { m ->
                FilterChip(selected = a.minutes == m, onClick = { gate.answers = a.copy(minutes = m) }, label = { Text("$m min") })
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = a.stopSignal,
            onValueChange = { gate.answers = a.copy(stopSignal = it.take(160)) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("I stop when… (e.g. the reply is sent)") },
            singleLine = true,
        )
    }
    Question(5, "Will you defend this in tonight's 11:15 PM audit, or admit it was avoidance?") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = a.defend == true, onClick = { gate.answers = a.copy(defend = true) },
                label = { Text("I will defend it in the audit") }, modifier = Modifier.fillMaxWidth(),
            )
            FilterChip(
                selected = a.defend == false, onClick = { gate.answers = a.copy(defend = false) },
                label = { Text("It is avoidance") }, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    gate.errors.forEach { Text(it, color = OsColors.Bad, style = MaterialTheme.typography.bodySmall) }
    Button(onClick = gate::stayLocked, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        Text("Stay Locked & Win", style = MaterialTheme.typography.titleMedium)
    }
    OutlinedButton(onClick = gate::submit, enabled = gate.canSubmit, modifier = Modifier.fillMaxWidth()) {
        Text(if (gate.reflectionLeft > 0) "Reflect first · submit in ${gate.reflectionLeft}s" else "Submit answers")
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Waiting(text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(40.dp))
        Spacer(Modifier.height(16.dp))
        Text(text, color = OsColors.TextDim, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Approved(gate: GateController) {
    OsCard(accent = true) {
        Pill("APPROVED", OsColors.Good)
        Spacer(Modifier.height(8.dp))
        Text("${gate.approvedMinutes}-minute pass for ${gate.appName} only", style = MaterialTheme.typography.titleLarge)
        if (gate.feedback.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(gate.feedback, color = OsColors.TextDim)
        }
        Spacer(Modifier.height(8.dp))
        Text("It relocks by itself when the time is up.", color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
    }
    Button(onClick = gate::startApprovedPass, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        Text(if (gate.isTest) "Finish test" else "Start ${gate.approvedMinutes}-minute pass")
    }
    OutlinedButton(onClick = gate::stayLocked, modifier = Modifier.fillMaxWidth()) { Text("Changed my mind · Stay Locked") }
}

@Composable
private fun Challenged(gate: GateController) {
    OsCard(accent = true) {
        Pill("CHALLENGED", OsColors.Bad)
        Spacer(Modifier.height(8.dp))
        Text(gate.feedback.ifBlank { "This does not hold up. Stay with the block." }, style = MaterialTheme.typography.titleMedium)
    }
    Button(onClick = gate::stayLocked, modifier = Modifier.fillMaxWidth().height(64.dp)) {
        Text("Stay Locked & Win", style = MaterialTheme.typography.titleLarge)
    }
    Spacer(Modifier.height(24.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = gate::forceBreach) {
            Text(
                "Log Breach & Force ${GateController.BREACH_MINUTES}-Min Pass",
                color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun OfflineWait(gate: GateController) {
    OsCard {
        Pill("OFFLINE FAILSAFE", OsColors.Warn)
        Spacer(Modifier.height(8.dp))
        Text("Your coach is unreachable.", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text("Sit with your answers. A pass opens after the countdown.", color = OsColors.TextDim)
        Spacer(Modifier.height(20.dp))
        Text(
            "%d:%02d".format(gate.offlineLeft / 60, gate.offlineLeft % 60),
            style = MaterialTheme.typography.displayMedium,
            color = OsColors.VioletSoft,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
    Button(onClick = gate::stayLocked, modifier = Modifier.fillMaxWidth().height(58.dp)) {
        Text("Stay Locked & Win", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun OfflineReady(gate: GateController) {
    OsCard {
        Pill("OFFLINE FAILSAFE", OsColors.Warn)
        Spacer(Modifier.height(8.dp))
        Text("${gate.approvedMinutes}-minute pass available", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text("This unlock is logged and goes into tonight's audit.", color = OsColors.TextDim)
    }
    Button(onClick = gate::stayLocked, modifier = Modifier.fillMaxWidth().height(58.dp)) {
        Text("Stay Locked & Win", style = MaterialTheme.typography.titleMedium)
    }
    OutlinedButton(onClick = gate::startApprovedPass, modifier = Modifier.fillMaxWidth()) {
        Text(if (gate.isTest) "Finish test" else "Use ${gate.approvedMinutes}-minute pass")
    }
}
