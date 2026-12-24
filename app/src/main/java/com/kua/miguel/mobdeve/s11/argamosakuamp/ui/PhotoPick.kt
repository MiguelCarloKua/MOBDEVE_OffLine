package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.FileProvider
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Session
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Crop
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Photo
import kotlinx.coroutines.launch

/** Takes or picks a photo. No storage or camera permission: the camera app and the system photo picker do the work. */
class PhotoPicker(val camera: () -> Unit, val gallery: () -> Unit, val waiting: Uri?, val clear: () -> Unit, val done: (String) -> Unit)

@Composable
fun rememberPhotoPicker(crop: Boolean = true, onPhoto: (String) -> Unit): PhotoPicker {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onPhoto)
    // Kept while the camera app is open, even if this app is closed meanwhile.
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var waiting by rememberSaveable { mutableStateOf<String?>(null) }
    fun got(uri: Uri) {
        if (crop) waiting = uri.toString()
        else scope.launch {
            val q = graph.settings.now().photoQuality
            val name = graph.photos.read(uri, q.pixels)?.let { keep(graph, it, null) }
            if (name != null) done(name) else graph.say(Words(R.string.photo_unreadable))
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) target?.let { got(Uri.parse(it)) } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::got) }
    return PhotoPicker(
        camera = {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".photos", graph.photos.cameraFile())
            target = uri.toString()
            try {
                camera.launch(uri)
            } catch (e: ActivityNotFoundException) {
                graph.say(Words(R.string.no_camera))
            }
        },
        gallery = {
            try {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } catch (e: ActivityNotFoundException) {
                graph.say(Words(R.string.no_gallery))
            }
        },
        waiting = waiting?.let(Uri::parse), clear = { waiting = null }, done = { done(it) },
    )
}

private suspend fun keep(graph: com.kua.miguel.mobdeve.s11.argamosakuamp.Graph, b: Bitmap, crop: Crop?): String? {
    val store = (graph.session.value as? Session.Open)?.store ?: return null
    val name = graph.photos.save(store.owner, b, crop, graph.settings.now().photoQuality) ?: return null
    store.dao.addPhotos(listOf(Photo(name, graph.clock())))
    return name
}

/** Shown over a screen after a photo was picked. */
@Composable
fun BoxScope.PhotoOverlay(picker: PhotoPicker) {
    val uri = picker.waiting ?: return
    val graph = LocalGraph.current
    var picture by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri) {
        picture = graph.photos.read(uri, 2048)
        if (picture == null) { graph.say(Words(R.string.photo_unreadable)); picker.clear() }
    }
    CropPhoto(picture, onRotate = { picture = picture?.let { Bitmap.createBitmap(it, 0, 0, it.width, it.height, Matrix().apply { postRotate(90f) }, true) } }, onClose = picker.clear) { b, crop ->
        val name = keep(graph, b, crop)
        picker.clear()
        if (name != null) picker.done(name) else graph.say(Words(R.string.photo_not_saved))
    }
}

/** Drag and pinch to choose the square, or use the buttons. */
@Composable
fun BoxScope.CropPhoto(picture: Bitmap?, onRotate: () -> Unit, onClose: () -> Unit, onUse: suspend (Bitmap, Crop) -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var zoom by remember(picture) { mutableFloatStateOf(1f) }
    // The middle of the square, as a fraction of the picture.
    var center by remember(picture) { mutableStateOf(Offset(.5f, .5f)) }
    var busy by remember { mutableStateOf(false) }
    fun part(b: Bitmap): Crop {
        val side = minOf(b.width, b.height) / zoom
        val w = side / b.width; val h = side / b.height
        return Crop((center.x - w / 2).coerceIn(0f, 1 - w), (center.y - h / 2).coerceIn(0f, 1 - h), w, h)
    }

    fun settle(b: Bitmap, to: Offset) {
        val w = minOf(b.width, b.height) / zoom / b.width / 2; val h = minOf(b.width, b.height) / zoom / b.height / 2
        center = Offset(to.x.coerceIn(w, 1 - w), to.y.coerceIn(h, 1 - h))
    }
    BackHandler(onBack = onClose)
    val title = stringResource(R.string.crop_title)
    Column(
        Modifier.matchParentSize().zIndex(3f).background(p.bg).clickable(remember { MutableInteractionSource() }, null) {}
            .semantics { paneTitle = title }.windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        BackBar(title, onClose)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (picture == null) CircularProgressIndicator(color = p.primary)
            else BoxWithConstraints(Modifier.widthIn(max = 520.dp).aspectRatio(1f)) {
                val side = constraints.maxWidth.toFloat()
                val image = remember(picture) { picture.asImageBitmap() }
                val label = stringResource(R.string.crop_picture)
                Canvas(
                    Modifier.fillMaxSize().clipToBounds().semantics { contentDescription = label }.pointerInput(picture) {
                        detectTransformGestures { _, pan, z, _ ->
                            zoom = (zoom * z).coerceIn(1f, 5f)
                            val shown = minOf(picture.width, picture.height) / zoom
                            settle(picture, center - Offset(pan.x / side * shown / picture.width, pan.y / side * shown / picture.height))
                        }
                    },
                ) {
                    val c = part(picture)
                    drawImage(
                        image, srcOffset = IntOffset((c.left * picture.width).toInt(), (c.top * picture.height).toInt()),
                        srcSize = IntSize((c.width * picture.width).toInt().coerceAtLeast(1), (c.height * picture.height).toInt().coerceAtLeast(1)),
                        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                    )
                }
            }
        }
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.crop_help), style = Type.small, color = p.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBtn(R.drawable.ic_minus, stringResource(R.string.zoom_out), { zoom = (zoom / 1.25f).coerceAtLeast(1f); picture?.let { settle(it, center) } }, enabled = zoom > 1f)
                IconBtn(R.drawable.ic_plus, stringResource(R.string.zoom_in), { zoom = (zoom * 1.25f).coerceAtMost(5f) }, enabled = zoom < 5f)
                IconBtn(R.drawable.ic_rotate, stringResource(R.string.rotate), onRotate)
            }
            Btn(stringResource(R.string.use_photo), {
                picture?.let { b -> busy = true; scope.launch { onUse(b, part(b)); busy = false } }
            }, enabled = picture != null, busy = busy)
        }
    }
}

