package com.alexanderfamily.fridgeboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Family photos, copied into the app's private folder (at most 1920 px, turned the right way up). */
object PhotoStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "photos").apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.name.endsWith(".jpg") }?.sortedByDescending { it.lastModified() }.orEmpty()

    fun add(ctx: Context, uri: Uri): Boolean = try {
        val bmp = decode(ctx, uri) ?: throw IllegalStateException("Could not read the picture")
        val name = "p${System.currentTimeMillis()}${(100..999).random()}.jpg"
        val tmp = File(dir(ctx), "$name.tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }
        tmp.renameTo(File(dir(ctx), name))
    } catch (e: Exception) {
        Log.w("FridgeBoard", "Could not add a photo", e)
        false
    }

    fun remove(f: File) {
        f.delete()
    }

    private const val MAX = 1920

    private fun decode(ctx: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder turns photos the right way up by itself.
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { dec, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val k = minOf(1f, MAX.toFloat() / maxOf(w, h))
                dec.setTargetSize((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1))
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val r = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX) sample *= 2
        val bmp = r.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val deg = r.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        val k = minOf(1f, MAX.toFloat() / maxOf(bmp.width, bmp.height))
        val m = Matrix().apply { postRotate(deg); postScale(k, k) }
        return if (deg == 0f && k == 1f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    /** Loads a saved photo, made smaller when only a thumbnail is needed. */
    fun load(f: File, maxSide: Int): ImageBitmap? = try {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, b)
        var s = 1
        while (maxOf(b.outWidth, b.outHeight) / (s * 2) >= maxSide) s *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}

/** Slideshow settings. */
data class ShowPrefs(val idle: Int = 10, val secs: Int = 12)

class ShowState(val prefs: ShowPrefs, val setPrefs: (ShowPrefs) -> Unit, val start: () -> Unit, val photosChanged: () -> Unit)

val LocalShow = androidx.compose.runtime.compositionLocalOf<ShowState?> { null }

@Composable
private fun PhotoThumb(f: File, onRemove: () -> Unit) {
    val img by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { PhotoStore.load(f, 480) } }
    Box(Modifier.aspectRatio(1f).clip(panelShape(14.dp)).background(Color(0x22000000))) {
        img?.let { Image(it, contentDescription = "Family photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Text(
            "Remove",
            style = body(14.sp, 800, Color.White),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .background(Color(0xAA000000), panelShape(10.dp))
                .clickable { onRemove() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

/** Photos page: add family photos from the phone and remove them. */
@Composable
fun PhotosScreen() {
    val look = LocalLook.current
    val ctx = LocalContext.current
    val show = LocalShow.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf("") }
    val photos by produceState(emptyList<File>(), version) { value = withContext(Dispatchers.IO) { PhotoStore.list(ctx) } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            var ok = 0
            uris.forEachIndexed { i, u ->
                msg = "Adding photo ${i + 1} of ${uris.size}…"
                if (withContext(Dispatchers.IO) { PhotoStore.add(ctx, u) }) ok++
                version++
            }
            msg = if (ok == uris.size) "Added $ok photo${if (ok == 1) "" else "s"}." else "Added $ok of ${uris.size}. Some couldn’t be read."
            show?.photosChanged?.invoke()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val perRow = maxOf(2, ((maxWidth - 48.dp) / 170.dp).toInt())
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Family photos", style = body(28.sp, 900, look.ink))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                NavBar(
                    items = listOf("+ Add photos", "Slideshow"),
                    selected = -1,
                    thickBefore = -1,
                    onClick = { i ->
                        if (i == 0) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        else show?.start?.invoke()
                    },
                )
            }
            if (msg.isNotEmpty()) Text(msg, style = body(16.sp, 800, look.ink))
            val idle = show?.prefs?.idle ?: 10
            Text(
                "${photos.size} photo${if (photos.size == 1) "" else "s"}. " +
                    (if (idle > 0) "The slideshow starts after $idle minutes without a tap, or tap Slideshow. " else "Tap Slideshow to start it. ") +
                    "Photos stay on this device.",
                style = body(15.sp, 700, look.mute),
            )
            for (row in photos.chunked(perRow)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (f in row) {
                        Box(Modifier.weight(1f)) {
                            PhotoThumb(f) {
                                PhotoStore.remove(f)
                                version++
                                show?.photosChanged?.invoke()
                            }
                        }
                    }
                    repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private fun shadowed(size: Int, w: Int) = TextStyle(
    fontFamily = Nunito, fontWeight = FontWeight(w), fontSize = size.sp, color = Color.White,
    shadow = Shadow(Color.Black, Offset(0f, 3f), 14f),
)

/** Full-screen photos with the time, the next appointment and tonight's dinner. Tap to go back. */
@Composable
fun Slideshow(cal: CalPrefs, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val meals = LocalMeals.current.data
    val secs = LocalShow.current?.prefs?.secs ?: 12
    val photos by produceState(emptyList<File>()) { value = withContext(Dispatchers.IO) { PhotoStore.list(ctx).shuffled() } }
    var i by remember { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(photos, secs) {
        while (true) {
            delay(secs * 1000L)
            i++
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(10_000)
        }
    }
    val next by produceState<Ev?>(null, now.toLocalDate(), now.hour, now.minute / 10) {
        value = withContext(Dispatchers.IO) {
          try {
            val cals = CalendarRepo.calendars(ctx)
            val shown = cals.filter { cal.shows(it) }.map { it.id }.toSet()
            val t = LocalTime.now()
            CalendarRepo.events(ctx, LocalDate.now(), LocalDate.now(), shown)[LocalDate.now()].orEmpty()
                .firstOrNull { it.start != null && !it.start.isBefore(t) }
          } catch (e: Exception) {
            null
          }
        }
    }
    val current = photos.getOrNull(if (photos.isEmpty()) 0 else i % photos.size)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onExit() }
    ) {
        Crossfade(targetState = current, animationSpec = tween(1400), label = "photo") { f ->
            if (f != null) {
                val img by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { PhotoStore.load(f, 1920) } }
                img?.let { Image(it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 24.dp)) {
            Text(now.format(DateTimeFormatter.ofPattern("h:mm", Locale.getDefault())), style = shadowed(72, 900))
            val parts = listOfNotNull(
                next?.let { e -> "Next: ${e.start?.let { fmtT(it) } ?: ""} ${e.title}".trim() },
                meals.day(LocalDate.now()).dinner.takeIf { it.isNotBlank() }?.let { "Dinner: $it" },
            )
            if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), style = shadowed(22, 800))
        }
    }
}
