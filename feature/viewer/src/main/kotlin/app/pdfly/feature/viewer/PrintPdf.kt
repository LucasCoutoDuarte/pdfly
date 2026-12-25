package app.pdfly.feature.viewer

import android.content.Context
import android.os.*
import android.print.*
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.concurrent.thread

/** Hands the file to Android's print service as it is, so text stays sharp. [context] must be the activity. */
fun printPdf(context: Context, file: File, name: String) {
    val adapter = object : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
            if (signal.isCanceled) callback.onLayoutCancelled()
            else callback.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build(), old != new)
        }
        override fun onWrite(pages: Array<out PageRange>, target: ParcelFileDescriptor, signal: CancellationSignal, callback: WriteResultCallback) {
            val main = Handler(Looper.getMainLooper())
            thread(name = "print") {
                try {
                    FileOutputStream(target.fileDescriptor).use { out -> file.inputStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (!signal.isCanceled) { val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n) }
                    } }
                    main.post { if (signal.isCanceled) callback.onWriteCancelled() else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                } catch (e: IOException) { main.post { callback.onWriteFailed(null) } }
            }
        }
    }
    context.getSystemService(PrintManager::class.java).print(name, adapter, null)
}
