package com.alexanderfamily.fridgeboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Saves what went wrong when the app closes unexpectedly, so it can be shown next time. */
object CrashReport {
    private fun file(ctx: Context) = File(File(ctx.filesDir, "board").apply { mkdirs() }, "last-crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val text = "Fridge Board ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · " +
                    "${Build.MANUFACTURER} ${Build.MODEL}\n" + sw.toString().take(6000)
                file(app).writeText(text)
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(t, e)
        }
    }

    fun read(ctx: Context): String? = file(ctx).takeIf { it.exists() }?.readText()

    fun clear(ctx: Context) {
        file(ctx).delete()
    }
}

/** Shown at the top after a crash: what happened, with Copy and Dismiss. */
@Composable
fun CrashBanner() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf(CrashReport.read(ctx)) }
    val t = text ?: return
    val look = LocalLook.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp).panel(highlight = true).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("The app closed unexpectedly last time", style = body(18.sp, 900, look.panelInk))
        Text(
            "Tap Copy and paste it to Claude so the problem can be fixed.",
            style = body(15.sp, 700, look.panelMute),
        )
        Column(Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) {
            Text(t, style = body(12.sp, 500, look.panelMute))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton("Copy") {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Fridge Board crash", t))
            }
            SmallButton("Dismiss") {
                CrashReport.clear(ctx)
                text = null
            }
        }
    }
}
