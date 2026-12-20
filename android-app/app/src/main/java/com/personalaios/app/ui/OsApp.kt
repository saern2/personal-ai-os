package com.personalaios.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personalaios.app.di.AppContainer
import com.personalaios.app.ui.coach.CoachScreen
import com.personalaios.app.ui.command.CommandCenterScreen
import com.personalaios.app.ui.discipline.DisciplineScreen
import com.personalaios.app.ui.discipline.ProofDialog
import com.personalaios.app.ui.onboarding.OnboardingScreen
import com.personalaios.app.ui.settings.SettingsScreen
import com.personalaios.app.ui.theme.OsColors
import kotlinx.coroutines.delay

private data class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("Today", Icons.Filled.Home),
    Tab("Block", Icons.Filled.Lock),
    Tab("Coach", Icons.Filled.Star),
    Tab("Settings", Icons.Filled.Settings),
)

fun Context.openUrl(url: String): Boolean {
    if (url.isBlank()) return false
    return runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

@Composable
fun OsApp(container: AppContainer, openProofRequest: Boolean, onProofRequestHandled: () -> Unit) {
    val onboarded by container.prefs.onboardingDone.collectAsStateWithLifecycle()
    if (!onboarded) {
        OnboardingScreen(onDone = { container.prefs.setOnboardingDone() })
        return
    }

    val vm: OsViewModel = viewModel(factory = OsViewModel.factory(container))
    val demo by vm.demo.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showProof by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(openProofRequest) {
        if (openProofRequest) {
            showProof = true
            onProofRequestHandled()
        }
    }
    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }
    // Refresh while the app is visible: cheap in Practice Mode, gentle on the server otherwise.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, demo) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                vm.refresh()
                delay(if (demo) 30_000L else 300_000L)
            }
        }
    }

    Scaffold(
        containerColor = OsColors.Black,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = OsColors.Panel) {
                tabs.forEachIndexed { index, t ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = OsColors.VioletSoft,
                            selectedTextColor = OsColors.VioletSoft,
                            indicatorColor = OsColors.VioletDeep,
                            unselectedIconColor = OsColors.TextDim,
                            unselectedTextColor = OsColors.TextDim,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> CommandCenterScreen(vm, onSubmitProof = { showProof = true })
                1 -> DisciplineScreen(vm, onOpenSettings = { tab = 3 })
                2 -> CoachScreen(vm)
                else -> SettingsScreen(vm)
            }
        }
    }

    if (showProof) {
        ProofDialog(vm = vm, onDismiss = { showProof = false })
    }
}
