package com.alexanderfamily.fridgeboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LOOKS = listOf("chalk" to "Chalk Board", "paper" to "Paper")

@Composable
fun SettingsScreen(lookKey: String, onLook: (String) -> Unit) {
    val look = LocalLook.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", style = body(28.sp, 900, look.ink))

        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp)) {
            Text("Look", style = body(15.sp, 800, look.panelMute))
            Spacer(Modifier.height(8.dp))
            NavBar(
                items = LOOKS.map { it.second },
                selected = LOOKS.indexOfFirst { it.first == lookKey },
                thickBefore = -1,
                onClick = { onLook(LOOKS[it].first) },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Chalk Board: tan with dark chalkboard days. Paper: light cream with thin-lined day boxes.",
                style = body(15.sp, 700, look.panelMute),
            )
        }

        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp)) {
            Text("Coming next", style = body(15.sp, 800, look.panelMute))
            Spacer(Modifier.height(6.dp))
            Text(
                "Google Calendar sign-in, meals and recipes, then TomTom drive times and traffic alerts.",
                style = body(16.sp, 700, look.panelInk),
            )
        }

        Spacer(Modifier.height(8.dp))
        Text("Version ${BuildConfig.VERSION_NAME}", style = body(14.sp, 800, look.mute))
    }
}
