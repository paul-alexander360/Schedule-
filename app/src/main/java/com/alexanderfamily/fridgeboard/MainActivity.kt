package com.alexanderfamily.fridgeboard

import android.Manifest
import android.app.Activity
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.material3.HorizontalDivider
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import android.os.SystemClock
import android.view.MotionEvent

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The board lives on the fridge: keep the screen on while the app is open.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        CrashReport.install(applicationContext)
        val store = Store(applicationContext)
        applyFonts(store.look, store.appearance)
        readShare(intent)
        setContent { App(store, sharedLink) }
    }

    /** A recipe link shared to the board from Chrome or another app. */
    private val sharedLink = mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readShare(intent)
    }

    private fun readShare(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        RecipeImport.findLink(i.getStringExtra(Intent.EXTRA_TEXT))?.let { sharedLink.value = it }
    }

    // Every tap counts as "someone is using the board", for the slideshow timer.
    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        Idle.last = SystemClock.elapsedRealtime()
        return super.dispatchTouchEvent(ev)
    }
}

object Idle {
    @Volatile
    var last: Long = SystemClock.elapsedRealtime()
}

enum class Screen { Calendar, Meals, Shopping, Recipes, Photos, Looks, Settings }

/** What the screens need to know about Google Calendar. */
data class CalState(
    val permission: Boolean,
    val askedAndDenied: Boolean,
    val version: Int,
    val prefs: CalPrefs,
    val connect: () -> Unit,
    val openAppSettings: () -> Unit,
    val setPrefs: (CalPrefs) -> Unit,
)

@Composable
fun App(store: Store, sharedLink: MutableState<String?> = mutableStateOf(null)) {
    val ctx = LocalContext.current
    var calPerm by remember { mutableStateOf(CalendarRepo.hasPermission(ctx)) }
    var denied by remember { mutableStateOf(false) }
    var calVersion by remember { mutableIntStateOf(0) }
    var prefs by remember { mutableStateOf(store.calPrefs) }
    val askCal = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        calPerm = ok
        denied = !ok
        calVersion++
    }
    // Refresh when Android syncs new calendar changes, and once a minute.
    DisposableEffect(calPerm) {
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                calVersion++
            }
        }
        if (calPerm) {
            try {
                ctx.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, obs)
            } catch (_: Exception) {
            }
        }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            calPerm = CalendarRepo.hasPermission(ctx)
            calVersion++
        }
    }
    val cal = CalState(
        permission = calPerm,
        askedAndDenied = denied,
        version = calVersion,
        prefs = prefs,
        connect = { askCal.launch(Manifest.permission.READ_CALENDAR) },
        openAppSettings = {
            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        },
        setPrefs = { prefs = it; store.setCalPrefs(it); calVersion++ },
    )

    // Traffic: drive times from TomTom, checked once a minute.
    val engine = remember { TrafficEngine(ctx.applicationContext) }
    var drive by remember { mutableStateOf(store.drivePrefs) }
    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(600)
            blink = !blink
        }
    }
    LaunchedEffect(drive, prefs, calPerm) {
        delay(2_000)
        while (true) {
            if (calPerm) engine.refresh(drive, prefs)
            delay(60_000)
        }
    }
    val traffic = TrafficState(
        engine = engine,
        prefs = drive,
        setPrefs = {
            if (it.home != drive.home || it.key != drive.key) engine.forget()
            drive = it
            store.setDrivePrefs(it)
        },
    )

    // Meals and recipes, saved in meals.json.
    val mealStore = remember { MealStore(ctx.applicationContext) }
    var mealData by remember { mutableStateOf(mealStore.load()) }
    val meals = MealsState(mealData) { mealData = it; mealStore.save(it) }

    // Slideshow: starts by hand or after some minutes without a tap.
    var showPrefs by remember { mutableStateOf(store.showPrefs) }
    var showing by remember { mutableStateOf(false) }
    var hasPhotos by remember { mutableStateOf(PhotoStore.list(ctx).isNotEmpty()) }
    LaunchedEffect(showPrefs.idle, hasPhotos) {
        while (true) {
            delay(15_000)
            val idleMs = SystemClock.elapsedRealtime() - Idle.last
            if (!showing && hasPhotos && showPrefs.idle > 0 && idleMs >= showPrefs.idle * 60_000L) showing = true
        }
    }
    val show = ShowState(
        prefs = showPrefs,
        setPrefs = { showPrefs = it; store.setShowPrefs(it) },
        start = { showing = true },
        photosChanged = { hasPhotos = PhotoStore.list(ctx).isNotEmpty() },
    )
    var recipeFor by remember { mutableStateOf<String?>(null) }

    var lookKey by remember { mutableStateOf(store.look) }
    var appearance by remember { mutableStateOf(store.appearance) }
    var mode by remember { mutableStateOf(store.calendarMode) }
    var screen by remember { mutableStateOf(Screen.Calendar) }
    val look = boardLook(lookKey, appearance)
    val textScale = if (lookKey == "custom") appearance.textScale else 1f
    val density = LocalDensity.current
    val scaled = remember(density, textScale) { Density(density.density, density.fontScale * textScale) }

    // A shared recipe link opens the Recipes page with that recipe.
    LaunchedEffect(sharedLink.value) { if (sharedLink.value != null) screen = Screen.Recipes }

    BackHandler(enabled = screen != Screen.Calendar) { screen = Screen.Calendar }
    // On the calendar, Back asks before closing the board.
    var askClose by remember { mutableStateOf(false) }
    BackHandler(enabled = screen == Screen.Calendar) { askClose = true }

    CompositionLocalProvider(LocalDensity provides scaled, LocalLook provides look, LocalTraffic provides traffic, LocalBlink provides blink, LocalMeals provides meals, LocalShow provides show) {
        Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .background(look.page)
                .safeDrawingPadding()
        ) {
            Header(onPick = { screen = it }, onSlideshow = { showing = true })
            Box(Modifier.fillMaxWidth().height(2.dp).background(look.headerLine))
            CrashBanner()
            when (screen) {
                Screen.Calendar -> BoardScreen(
                    mode = mode,
                    onMode = { mode = it; store.setCalendarMode(it) },
                    cal = cal,
                )
                Screen.Meals -> MealsScreen()
                Screen.Shopping -> ShoppingScreen(onRecipe = { recipeFor = it })
                Screen.Recipes -> RecipesScreen()
                Screen.Photos -> PhotosScreen()
                Screen.Looks -> LooksScreen(
                    lookKey = lookKey,
                    onLook = {
                        // A first Custom look starts from the look that was showing.
                        if (it == "custom" && lookKey != "custom" && appearance == Appearance(base = appearance.base)) {
                            appearance = Appearance(base = lookKey)
                            store.setAppearance(appearance)
                        }
                        lookKey = it
                        store.setLook(it)
                        applyFonts(it, appearance)
                    },
                    a = appearance,
                    onChange = { appearance = it; store.setAppearance(it); applyFonts(lookKey, it) },
                )
                Screen.Settings -> SettingsScreen(cal = cal)
            }
        }
        recipeFor?.let { name ->
            val found = mealData.recipeBy(name)
            if (found != null) RecipeDialog(found.first, found.second) { recipeFor = null }
            else RecipeDialog(null, Recipe(name = name)) { recipeFor = null }
        }
        sharedLink.value?.let { link ->
            val same = mealData.recipes.entries.firstOrNull { it.value.url.isNotBlank() && RecipeImport.normalize(it.value.url) == RecipeImport.normalize(link) }
            if (same != null) RecipeDialog(same.key, same.value) { sharedLink.value = null }
            else RecipeDialog(null, Recipe(name = "", url = link), autoFetch = true) { sharedLink.value = null }
        }
        if (askClose) {
            AlertDialog(
                onDismissRequest = { askClose = false },
                confirmButton = {
                    TextButton(onClick = { askClose = false; closeApp(ctx) }) {
                        Text("Close", style = body(16.sp, 800, Color(0xFF263C50)))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { askClose = false }) { Text("Stay", style = body(16.sp, 800, Color(0xFF263C50))) }
                },
                title = { Text("Close Fridge Board?", style = body(22.sp, 900, Color(0xFF2B2319))) },
                text = { Text("Everything is saved. Open it again from its icon.", style = body(15.sp, 700, Color(0xFF5A4A35))) },
            )
        }
        if (showing) {
            BackHandler { showing = false; Idle.last = SystemClock.elapsedRealtime() }
            Slideshow(cal = prefs) { showing = false; Idle.last = SystemClock.elapsedRealtime() }
        }
        }
    }
}

@Composable
private fun Header(onPick: (Screen) -> Unit, onSlideshow: () -> Unit) {
    val menuCtx = LocalContext.current
    val look = LocalLook.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(10_000)
        }
    }
    var open by remember { mutableStateOf(false) }
    val small = LocalConfiguration.current.screenWidthDp < 600
    val time = now.format(DateTimeFormatter.ofPattern("h:mm", Locale.getDefault()))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))

    Row(
        Modifier
            .fillMaxWidth()
            .background(look.header)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(if (look.rounded) 14.dp else 0.dp))
                    .background(look.headerButton)
                    .clickable { open = true },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(24.dp)) {
                    val w = size.width
                    for (y in listOf(0.22f, 0.5f, 0.78f)) {
                        drawLine(
                            look.ink, Offset(0f, size.height * y), Offset(w, size.height * y),
                            strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round,
                        )
                    }
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { MenuText("Calendar") }, onClick = { open = false; onPick(Screen.Calendar) })
                DropdownMenuItem(text = { MenuText("Meals") }, onClick = { open = false; onPick(Screen.Meals) })
                DropdownMenuItem(text = { MenuText("Shopping list") }, onClick = { open = false; onPick(Screen.Shopping) })
                DropdownMenuItem(text = { MenuText("Recipes") }, onClick = { open = false; onPick(Screen.Recipes) })
                DropdownMenuItem(text = { MenuText("Photos") }, onClick = { open = false; onPick(Screen.Photos) })
                DropdownMenuItem(text = { MenuText("Slideshow") }, onClick = { open = false; onSlideshow() })
                DropdownMenuItem(text = { MenuText("Looks") }, onClick = { open = false; onPick(Screen.Looks) })
                DropdownMenuItem(text = { MenuText("Settings") }, onClick = { open = false; onPick(Screen.Settings) })
                HorizontalDivider()
                DropdownMenuItem(text = { MenuText("Close app") }, onClick = { open = false; closeApp(menuCtx) })
            }
        }
        Text(time, style = TextStyle(fontFamily = TitleFont.value, fontWeight = FontWeight.Bold, fontSize = if (small) 34.sp else 44.sp, color = look.ink))
        Text(date, style = TextStyle(fontFamily = TitleFont.value, fontWeight = FontWeight.Bold, fontSize = if (small) 20.sp else 28.sp, color = look.ink))
        Spacer(Modifier.width(1.dp))
    }
}

@Composable
private fun MenuText(s: String) {
    Text(s, style = TextStyle(fontFamily = Nunito, fontWeight = FontWeight(800), fontSize = 18.sp))
}

/** Closes the board and removes it from the recent apps list. */
private fun closeApp(ctx: Context) {
    var c: Context? = ctx
    while (c is ContextWrapper && c !is Activity) c = c.baseContext
    (c as? Activity)?.finishAndRemoveTask()
}
