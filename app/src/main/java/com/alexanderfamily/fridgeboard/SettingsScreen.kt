package com.alexanderfamily.fridgeboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
fun SettingsScreen(lookKey: String, onLook: (String) -> Unit, cal: CalState) {
    val look = LocalLook.current
    val ctx = LocalContext.current
    val calendars by produceState(emptyList<CalInfo>(), cal.version, cal.permission) {
        value = withContext(Dispatchers.IO) { CalendarRepo.calendars(ctx) }
    }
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
            Text("Google calendars", style = body(15.sp, 800, look.panelMute))
            Spacer(Modifier.height(6.dp))
            if (!cal.permission) {
                Text(
                    if (cal.askedAndDenied) "Calendar access is turned off. Open the app settings, tap Permissions, then Calendars, and allow it."
                    else "Allow Fridge Board to read the calendars on this device.",
                    style = body(16.sp, 700, look.panelInk),
                )
                Spacer(Modifier.height(8.dp))
                SmallButton(if (cal.askedAndDenied) "Open app settings" else "Connect Google Calendar") {
                    if (cal.askedAndDenied) cal.openAppSettings() else cal.connect()
                }
            } else if (calendars.isEmpty()) {
                Text("No calendars found on this device yet.", style = body(16.sp, 700, look.panelInk))
            } else {
                Text("Tick the calendars to show on the board.", style = body(15.sp, 700, look.panelMute))
                for (c in calendars) {
                    val shown = c.id !in cal.hidden
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { cal.setHidden(if (shown) cal.hidden + c.id else cal.hidden - c.id) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = shown,
                            onCheckedChange = { cal.setHidden(if (it) cal.hidden - c.id else cal.hidden + c.id) },
                            colors = CheckboxDefaults.colors(checkedColor = Color(c.color), uncheckedColor = Color(c.color)),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = body(17.sp, 800, look.panelInk))
                            if (c.account.isNotBlank() && c.account != c.name) {
                                Text(c.account, style = body(13.sp, 700, look.panelMute))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Calendars come from the Google accounts on this device. To add the family calendar, add the " +
                    "2002alexanderfamilycalendar Google account in the device’s Settings → Accounts (or share the calendar " +
                    "with an account already there), and make sure Calendar sync is on for it.",
                style = body(14.sp, 700, look.panelMute),
            )
        }

        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp)) {
            Text("Coming next", style = body(15.sp, 800, look.panelMute))
            Spacer(Modifier.height(6.dp))
            Text(
                "Meals and recipes, then TomTom drive times and traffic alerts.",
                style = body(16.sp, 700, look.panelInk),
            )
        }

        Spacer(Modifier.height(8.dp))
        Text("Version ${BuildConfig.VERSION_NAME}", style = body(14.sp, 800, look.mute))
    }
}
