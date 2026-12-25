package app.pdfly

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import app.pdfly.core.designsystem.Tool

/** What another app, or a shortcut, asked for. */
sealed interface Incoming {
    data class Read(val uri: Uri) : Incoming
    data class Pdfs(val uris: List<Uri>) : Incoming
    data class Images(val uris: List<Uri>) : Incoming
    data object Scan : Incoming
    data class Open(val tool: Tool) : Incoming
}

fun Intent.incoming(typeOf: (Uri) -> String?): Incoming? = when (action) {
    Intent.ACTION_VIEW -> data?.takeIf { it.isSafe() }?.let { Incoming.Read(it) }
    Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
        val uris = (if (action == Intent.ACTION_SEND) listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
        else IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()).filter { it.isSafe() }
        // A mixed selection arrives as */*, so each file says what it is.
        val (images, others) = uris.partition { (typeOf(it) ?: type).orEmpty().startsWith("image/") }
        if (others.isNotEmpty()) Incoming.Pdfs(others) else if (images.isNotEmpty()) Incoming.Images(images) else null
    }
    "app.pdfly.action.SCAN" -> Incoming.Scan
    "app.pdfly.action.TOOL" -> getStringExtra("tool")?.let { name -> Tool.entries.find { it.name == name } }?.let { Incoming.Open(it) }
    else -> null
}

/** Only content: a file: address from another app could point at this app's own private files. */
private fun Uri.isSafe() = scheme == "content"
