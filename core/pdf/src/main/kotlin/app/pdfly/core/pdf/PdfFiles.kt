package app.pdfly.core.pdf

import android.content.Context
import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Opens and saves documents with their buffers on disk, so a big PDF does not need as much RAM. */
@Singleton
class PdfFiles @Inject constructor(@ApplicationContext val context: Context) {
    init { PDFBoxResourceLoader.init(context) }

    /** Suffix that says what was done, in the language of the app. */
    fun tag(id: Int, vararg args: Any) = "_" + context.getString(id, *args)

    /** Number of pages, or the reason the file cannot be used. */
    fun inspect(input: PdfInput, context: ToolContext): Int = open(input, context).use { it.numberOfPages }

    /** Copy without password for previews, because the system renderer does not take one. */
    fun plainCopy(input: PdfInput, context: ToolContext): java.io.File = open(input, context).use { save(it, "preview", context).file }

    fun memory(dir: File): MemoryUsageSetting = MemoryUsageSetting.setupTempFileOnly().setTempDir(dir)

    /** Carries the producer from the start, so trial saves weigh the same as the final one. */
    fun create(context: ToolContext) = PDDocument(memory(context.dir)).apply { documentInformation.producer = "PDFly" }

    fun open(input: PdfInput, context: ToolContext): PDDocument = try {
        PDDocument.load(input.file, input.password.orEmpty(), memory(context.dir)).also {
            if (it.numberOfPages == 0) { it.close(); throw ToolException(ToolFailure.DAMAGED_FILE) }
        }
    } catch (e: InvalidPasswordException) {
        throw ToolException(ToolFailure.PASSWORD_REQUIRED, e)
    } catch (e: IOException) {
        throw ToolException(if (context.dir.usableSpace < MIN_SPACE) ToolFailure.OUT_OF_SPACE else ToolFailure.DAMAGED_FILE, e)
    }

    /** Decrypted input that was opened with a password stays decrypted only when [keepEncryption] is off. */
    fun save(document: PDDocument, name: String, context: ToolContext, keepEncryption: Boolean = false): ToolOutput {
        if (!keepEncryption && document.isEncrypted) document.isAllSecurityToBeRemoved = true
        document.documentInformation.producer = "PDFly"
        return write(name, "pdf", context) { document.save(it) }
    }

    /** The final name appears only after a complete write. */
    fun write(name: String, extension: String, context: ToolContext, body: (OutputStream) -> Unit): ToolOutput {
        val part = File.createTempFile("out", ".part", context.dir)
        try {
            part.outputStream().buffered().use(body)
            val target = File(context.dir, part.name.removeSuffix(".part") + ".$extension")
            if (!part.renameTo(target)) throw IOException("Could not finish ${target.name}")
            return ToolOutput(target, "${name.substringBeforeLast(".$extension")}.$extension")
        } catch (e: IOException) {
            part.delete()
            if (context.dir.usableSpace < MIN_SPACE) throw ToolException(ToolFailure.OUT_OF_SPACE, e)
            throw e
        }
    }

    private companion object { const val MIN_SPACE = 5L * 1024 * 1024 }
}

val PdfInput.baseName: String get() = name.removeSuffix(".pdf").removeSuffix(".PDF")

internal suspend fun ToolContext.step(done: Int, total: Int) {
    currentCoroutineContext().ensureActive()
    progress.report(done, total)
}
