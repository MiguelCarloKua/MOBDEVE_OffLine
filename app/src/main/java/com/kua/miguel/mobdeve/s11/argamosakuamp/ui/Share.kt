package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Words
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Aisle
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.FileRead
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Files
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Item
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.Measure
import com.kua.miguel.mobdeve.s11.argamosakuamp.domain.qtyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** The list as plain text that reads well in any chat. */
fun shareText(list: ShopList, items: List<Item>, aisles: List<Aisle>, other: String): String = buildString {
    append(list.name).append('\n')
    for (g in byAisle(items, aisles)) {
        append('\n').append(g.title ?: other).append('\n')
        for (i in g.items) {
            append("- ").append(i.name)
            if (i.qty != 1.0 || i.measure != Measure.PIECE) append(", ").append(qtyText(i.qty)).append(if (i.measure == Measure.PIECE) "" else " " + i.unit)
            listOfNotNull(i.brand, i.note).joinToString(", ").let { if (it.isNotEmpty()) append(" (").append(it).append(')') }
            append('\n')
        }
    }
}.trimEnd()

@Composable
fun BoxScope.ShareSheet(list: ShopList, items: List<Item>, aisles: List<Aisle>, onClose: () -> Unit) {
    val context = LocalContext.current
    val graph = LocalGraph.current
    val other = stringResource(R.string.aisle_other)
    val title = stringResource(R.string.share_list)
    Sheet(title, onClose) {
        Column {
            OpenRow(stringResource(R.string.share_text), {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText(list, items, aisles, other)), title))
                onClose()
            }, icon = R.drawable.ic_document, value = stringResource(R.string.share_text_help))
            OpenRow(stringResource(R.string.share_file), {
                try {
                    val dir = File(context.cacheDir, "shared").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                    val file = File(dir, fileName(list.name) + ".offline.json").apply { writeText(Files.shared(list.name, items)) }
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".photos", file)
                    val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = android.content.ClipData.newRawUri(null, uri)
                    context.startActivity(Intent.createChooser(send, title))
                } catch (e: IOException) {
                    graph.say(Words(R.string.file_not_saved))
                }
                onClose()
            }, icon = R.drawable.ic_share, value = stringResource(R.string.share_file_help))
        }
    }
}

fun fileName(name: String) = name.map { if (it.isLetterOrDigit()) it else '-' }.joinToString("").trim('-').ifEmpty { "list" }.take(40)

/** Opens the system file picker and reads the chosen file. Nothing is changed until [onRead] decides. */
@Composable
fun rememberImport(onRead: (FileRead) -> Unit): () -> Unit {
    val context = LocalContext.current
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = readText(context, uri)
            onRead(if (text == null) FileRead.TooBig else withContext(Dispatchers.Default) { Files.read(text) })
        }
    }
    return {
        try {
            open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
        } catch (e: android.content.ActivityNotFoundException) {
            graph.say(Words(R.string.no_files_app))
        }
    }
}

/** Reads at most what we accept, so a huge file cannot fill the memory. Null when it is larger; empty when unreadable. */
private suspend fun readText(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.use { s ->
            val out = ByteArrayOutputStream(); val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = s.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > Files.MAX_BYTES) return@withContext null
            }
            out.toString("UTF-8").removePrefix("\uFEFF")
        } ?: ""
    } catch (e: IOException) {
        ""
    } catch (e: SecurityException) {
        ""
    }
}

/** What to say about a file that cannot be used. Null when it can. */
fun fileProblem(r: FileRead): Words? = when (r) {
    FileRead.NotOurs -> Words(R.string.file_not_ours)
    FileRead.Newer -> Words(R.string.file_newer)
    FileRead.TooBig -> Words(R.string.file_too_big)
    else -> null
}

/** Puts a list somebody shared next to the ones already here. */
suspend fun importList(graph: Graph, store: com.kua.miguel.mobdeve.s11.argamosakuamp.data.Store, read: FileRead.SharedList): String {
    val id = store.saveList(null, read.name, "blue", "other", null)
    read.items.forEach { store.addItem(it.copy(listId = id)) }
    graph.settings.change { it.copy(currentList = id) }
    return id
}
