package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Piano
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.StudioTab
import com.example.ui.components.PhosphorOscilloscope
import com.example.ui.screens.KeysScreen
import com.example.ui.screens.PadsScreen
import com.example.ui.screens.SequencerScreen
import com.example.ui.screens.SynthScreen
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CrimsonScar
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MistCyan
import com.example.ui.theme.ScarAmber
import com.example.ui.theme.ScarsSynthTheme
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SlateText
import com.example.ui.theme.StudioBezel
import com.example.ui.theme.StudioChassis
import com.example.ui.theme.StudioDeck
import com.example.ui.theme.StudioDeckElevated
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            ScarsSynthTheme {
                ScarsStudioApp()
            }
        }
    }
}

@Composable
private fun ScarsStudioApp(viewModel: StudioViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Navigate back to Keys tab from secondary tabs before exiting app
    BackHandler(enabled = state.activeTab != StudioTab.KEYS) {
        viewModel.selectTab(StudioTab.KEYS)
    }

    Scaffold(
        containerColor = StudioChassis,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            StudioTopBar(
                viewModel = viewModel,
                statusBanner = state.statusBanner,
                dspLoadPercent = state.dspLoadPercent,
                dspGuardActive = state.dspGuardActive,
                onPanic = viewModel::panicAll
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = StudioDeck,
                tonalElevation = 0.dp,
                modifier = Modifier.border(width = 1.dp, color = StudioBezel)
            ) {
                StudioTab.entries.forEach { tab ->
                    val selected = state.activeTab == tab
                    val (selectedIcon, unselectedIcon) = when (tab) {
                        StudioTab.KEYS -> Icons.Rounded.Piano to Icons.Outlined.Piano
                        StudioTab.SYNTH -> Icons.Rounded.Tune to Icons.Outlined.Tune
                        StudioTab.PADS -> Icons.Rounded.GridView to Icons.Outlined.GridView
                        StudioTab.SEQ -> Icons.Rounded.ViewWeek to Icons.Outlined.ViewWeek
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.selectTab(tab) },
                        icon = {
                            Icon(
                                imageVector = if (selected) selectedIcon else unselectedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = StudioChassis,
                            selectedTextColor = ScarAmber,
                            indicatorColor = ScarAmber,
                            unselectedIconColor = SlateText,
                            unselectedTextColor = SlateMuted
                        ),
                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF101319), StudioChassis, Color(0xFF0A0B0E))
                    )
                )
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        ) {
            when (state.activeTab) {
                StudioTab.KEYS -> KeysScreen(state = state, viewModel = viewModel)
                StudioTab.SYNTH -> SynthScreen(state = state, viewModel = viewModel)
                StudioTab.PADS -> PadsScreen(state = state, viewModel = viewModel)
                StudioTab.SEQ -> SequencerScreen(state = state, viewModel = viewModel)
            }
        }
    }

    if (state.showSaveDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSaveDialog,
            containerColor = StudioDeckElevated,
            titleContentColor = BoneWhite,
            title = {
                Text("Save Custom Patch", style = MaterialTheme.typography.headlineSmall)
            },
            text = {
                OutlinedTextField(
                    value = state.patchNameInput,
                    onValueChange = viewModel::updatePatchNameInput,
                    label = { Text("Patch name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_patch_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::saveCustomPatch,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ScarAmber,
                        contentColor = StudioChassis
                    ),
                    modifier = Modifier.testTag("confirm_save_patch_button")
                ) {
                    Text("SAVE")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissSaveDialog) {
                    Text("CANCEL", color = SlateText)
                }
            }
        )
    }
}

@Composable
private fun StudioTopBar(
    viewModel: StudioViewModel,
    statusBanner: String?,
    dspLoadPercent: Int,
    dspGuardActive: Boolean,
    onPanic: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioChassis)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = BoneWhite
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.brand_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = ScarAmber
                    )
                    Text(
                        text = if (dspGuardActive) "GUARD $dspLoadPercent%" else "DSP $dspLoadPercent%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (dspGuardActive) CrimsonScar else MistCyan.copy(alpha = 0.8f)
                    )
                }
            }
            // Live hardware oscilloscope trace in the header
            PhosphorOscilloscope(
                audioEngine = viewModel.audioEngine,
                traceColor = if (dspGuardActive) CrimsonScar else MistCyan,
                peakColor = ScarAmber,
                contentDesc = stringResource(R.string.cd_oscilloscope),
                modifier = Modifier
                    .width(106.dp)
                    .height(36.dp)
            )
            // Instant click-free PANIC mute/tail reset (48dp touch target)
            IconButton(
                onClick = onPanic,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(CrimsonScar.copy(alpha = 0.14f))
                    .border(1.dp, CrimsonScar.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .testTag("panic_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.VolumeOff,
                    contentDescription = "Panic mute and reset stuck notes",
                    tint = CrimsonScar,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = statusBanner != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            if (statusBanner != null) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = StudioDeckElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MistCyan.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                ) {
                    Text(
                        text = statusBanner,
                        style = MaterialTheme.typography.labelMedium,
                        color = MistCyan,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
