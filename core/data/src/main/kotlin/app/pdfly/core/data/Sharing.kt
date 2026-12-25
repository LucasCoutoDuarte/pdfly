package app.pdfly.core.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

fun File.mimeType() = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase()) ?: "application/octet-stream"
fun Context.uriOf(file: File): Uri = FileProvider.getUriForFile(this, "$packageName.files", file)

fun Context.share(files: List<File>) {
    if (files.isEmpty()) return
    val uris = ArrayList(files.map(::uriOf))
    val type = files.map { it.mimeType() }.distinct().singleOrNull() ?: "*/*"
    val intent = (if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris))
        .setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Without ClipData, some apps never receive the permission to read.
    intent.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    startActivity(Intent.createChooser(intent, null))
}

fun Context.openElsewhere(file: File) {
    try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(file), file.mimeType()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
    catch (e: ActivityNotFoundException) { share(listOf(file)) }
}

/** Files on their way to a tool: chosen in Files, or sent by another app. */
@Singleton
class Inbox @Inject constructor() {
    private var waiting = emptyList<Uri>()
    @Synchronized fun put(uris: List<Uri>) { waiting = uris }
    @Synchronized fun take(): List<Uri> = waiting.also { waiting = emptyList() }
}
