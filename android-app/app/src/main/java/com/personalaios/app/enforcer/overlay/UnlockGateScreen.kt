package com.personalaios.app.enforcer.overlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.LinearProgressIndicator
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
import com.personalaios.app.ui.theme.OsColors

/** The 5-question unlock flow, one question at a time. Validation and timers live in [GateController]. */
@Composable
fun UnlockGateScreen(gate: GateController) {
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 20.dp),
    ) {
        when (gate.phase) {
            Phase.FORM -> Stepper(gate)
            Phase.EVALUATING -> Waiting()
            Phase.APPROVED -> Result(
                title = "You have ${gate.approvedMinutes} minutes",
                body = gate.feedback.ifBlank { "Do that one thing, then come back." },
                note = "${gate.appName} closes again by itself when the time is up.",
                primary = if (gate.isTest) "Finish practice" else "Open for ${gate.approvedMinutes} minutes",
                onPrimary = gate::startApprovedPass,
                quiet = "Never mind, go back",
                onQuiet = gate::stayLocked,
            )
            Phase.CHALLENGED -> Result(
                title = "Not this time",
                body = gate.feedback.ifBlank { "This does not hold up. Stay with your task." },
                note = null,
                primary = "Go Back",
                onPrimary = gate::stayLocked,
                quiet = "Open for ${GateController.BREACH_MINUTES} minutes anyway",
                onQuiet = gate::forceBreach,
            )
            Phase.OFFLINE_WAIT -> OfflineWait(gate)
            Phase.OFFLINE_READY -> Result(
                title = "You can open it for ${gate.approvedMinutes} minutes",
                body = "Your coach could not be reached, so this goes into tonight's review.",
                note = null,
                primary = "Go Back",
                onPrimary = gate::stayLocked,
                quiet = if (gate.isTest) "Finish practice" else "Open for ${gate.approvedMinutes} minutes",
                onQuiet = gate::startApprovedPass,
            )
        }
    }
}

@Composable
private fun Stepper(gate: GateController) {
    val a = gate.answers
    val step = gate.step
    Text("Step ${step + 1} of ${AnswerValidator.STEPS}", color = OsColors.TextDim, style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(10.dp))
    LinearProgressIndicator(
        progress = { (step + 1f) / AnswerValidator.STEPS },
        modifier = Modifier.fillMaxWidth().height(4.dp),
        color = OsColors.Violet,
        trackColor = OsColors.Outline,
    )
    Spacer(Modifier.height(36.dp))

    when (step) {
        0 -> {
            Question("What exactly will you do in ${gate.appName}?", "One specific thing, in a full sentence.")
            OutlinedTextField(
                value = a.task,
                onValueChange = { gate.answers = a.copy(task = it.take(200)) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("e.g. Reply to Ahmed about the invoice") },
                minLines = 3,
            )
        }
        1 -> {
            Question("What is this, honestly?", null)
            Choice("It moves today's main goal forward", a.category == 'A') { gate.answers = a.copy(category = 'A') }
            Choice("It is urgent and cannot wait", a.category == 'B') { gate.answers = a.copy(category = 'B') }
            Choice("I just feel like it", a.category == 'C') { gate.answers = a.copy(category = 'C') }
        }
        2 -> {
            val left = gate.minutesLeftInBlock()
            val context = listOfNotNull(
                left?.let { "$it minutes left in this task." },
                gate.laggingQuota?.let { "$it so far today." },
            ).joinToString(" ")
            Question("What goes wrong if you wait until ${gate.blockEndPkt}?", context.ifBlank { null })
            OutlinedTextField(
                value = a.delayCost,
                onValueChange = { gate.answers = a.copy(delayCost = it.take(300)) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("The real cost, or admit there is none") },
                minLines = 3,
            )
        }
        3 -> {
            Question("How long, and when do you stop?", null)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AnswerValidator.ALLOWED_MINUTES.forEach { m ->
                    FilterChip(selected = a.minutes == m, onClick = { gate.answers = a.copy(minutes = m) }, label = { Text("$m min") })
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = a.stopSignal,
                onValueChange = { gate.answers = a.copy(stopSignal = it.take(160)) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("I stop when… (e.g. the reply is sent)") },
                singleLine = true,
            )
        }
        else -> {
            Question("Will you stand by this in tonight's review?", null)
            Choice("Yes, I will stand by it", a.defend == true) { gate.answers = a.copy(defend = true) }
            Choice("No, I am avoiding my work", a.defend == false) { gate.answers = a.copy(defend = false) }
        }
    }

    gate.errors.forEach {
        Spacer(Modifier.height(10.dp))
        Text(it, color = OsColors.Bad, style = MaterialTheme.typography.bodySmall)
    }

    Spacer(Modifier.height(36.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (step > 0) {
            OutlinedButton(onClick = gate::back, modifier = Modifier.weight(1f).height(54.dp)) { Text("Back") }
        }
        val waiting = gate.isLastStep && gate.reflectionLeft > 0
        Button(onClick = gate::next, enabled = !waiting, modifier = Modifier.weight(1f).height(54.dp)) {
            Text(
                when {
                    waiting -> "Send in ${gate.reflectionLeft}s"
                    gate.isLastStep -> "Send"
                    else -> "Next"
                },
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = gate::stayLocked) { Text("Never mind, go back", color = OsColors.TextDim) }
    }
}

@Composable
private fun Question(title: String, hint: String?) {
    Text(title, style = MaterialTheme.typography.headlineSmall)
    if (hint != null) {
        Spacer(Modifier.height(8.dp))
        Text(hint, color = OsColors.TextDim)
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, modifier = Modifier.padding(vertical = 10.dp)) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    )
}

@Composable
private fun Waiting() {
    Column(Modifier.fillMaxWidth().padding(vertical = 120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(36.dp), color = OsColors.Violet)
        Spacer(Modifier.height(20.dp))
        Text("Your coach is reading your answers…", color = OsColors.TextDim, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Result(
    title: String,
    body: String,
    note: String?,
    primary: String,
    onPrimary: () -> Unit,
    quiet: String,
    onQuiet: () -> Unit,
) {
    Spacer(Modifier.height(72.dp))
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(14.dp))
    Text(body, style = MaterialTheme.typography.bodyLarge)
    if (note != null) {
        Spacer(Modifier.height(10.dp))
        Text(note, color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.height(48.dp))
    Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth().height(60.dp)) {
        Text(primary, style = MaterialTheme.typography.titleMedium)
    }
    Spacer(Modifier.height(12.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(onClick = onQuiet) { Text(quiet, color = OsColors.TextDim) }
    }
}

@Composable
private fun OfflineWait(gate: GateController) {
    Spacer(Modifier.height(72.dp))
    Text("Take a breath", style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(14.dp))
    Text("Your coach cannot be reached right now. You can open the app when the timer ends.", style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(40.dp))
    Text(
        "%d:%02d".format(gate.offlineLeft / 60, gate.offlineLeft % 60),
        style = MaterialTheme.typography.displayMedium,
        color = OsColors.VioletSoft,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(48.dp))
    Button(onClick = gate::stayLocked, modifier = Modifier.fillMaxWidth().height(60.dp)) {
        Text("Go Back", style = MaterialTheme.typography.titleMedium)
    }
}
