package com.alexanderfamily.fridgeboard

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val REPO = "paul-alexander360/Schedule-"
const val APK_URL = "https://github.com/$REPO/releases/latest/download/FridgeBoard.apk"

/** The build number of the newest app on GitHub (the N in 1.0.N), or null if it can't be checked. */
private fun latestBuild(): Int? = try {
    val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (c.responseCode !in 200..299) null
        else {
            val name = JSONObject(c.inputStream.bufferedReader().readText()).optString("name")
            Regex("""1\.0\.(\d+)""").find(name)?.groupValues?.get(1)?.toIntOrNull()
        }
    } finally {
        c.disconnect()
    }
} catch (e: Exception) {
    Log.w("FridgeBoard", "Could not check for updates", e)
    null
}

/** Settings card: this version, the newest one, and an Update button that downloads it. */
@Composable
fun UpdateCard() {
    val look = LocalLook.current
    val ctx = LocalContext.current
    val latest by produceState<Int?>(null) { value = withContext(Dispatchers.IO) { latestBuild() } }
    val mine = BuildConfig.VERSION_CODE
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().panel().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("App version", style = body(15.sp, 800, look.panelMute))
        Text("This app: ${BuildConfig.VERSION_NAME}", style = body(17.sp, 800, look.panelInk))
        val l = latest
        Text(
            when {
                l == null -> "Checking for a newer version…"
                l > mine -> "A newer version is ready: 1.0.$l"
                else -> "You have the newest version."
            },
            style = body(15.sp, 700, if (l != null && l > mine) look.accent else look.panelMute),
        )
        SmallButton("Update") {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APK_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        Text(
            "Downloads the newest app. When it finishes, tap the download and choose Install (update). Never uninstall first.",
            style = body(13.sp, 700, look.panelMute),
        )
    }
}
