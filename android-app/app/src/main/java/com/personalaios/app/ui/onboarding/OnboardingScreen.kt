package com.personalaios.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalaios.app.ui.components.OsCard
import com.personalaios.app.ui.components.Pill
import com.personalaios.app.ui.settings.PermissionChecklist
import com.personalaios.app.ui.theme.OsColors

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(OsColors.Black)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Pill("SETUP")
        Text("Focus OS", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Focus OS needs a few permissions to keep distracting apps closed while you work. Allow them now, or later in Settings.",
            color = OsColors.TextDim,
        )
        OsCard { PermissionChecklist() }
        OsCard {
            Text("You cannot lock yourself out", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Phone calls, your home screen and Settings are never blocked. Apps are only kept closed during your focus hours, and there is always a way through, even offline.",
                color = OsColors.TextDim,
            )
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("Get Started", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "Practice Mode is on: the app runs with sample data until your server is connected.",
            color = OsColors.TextDim, style = MaterialTheme.typography.bodySmall,
        )
    }
}
