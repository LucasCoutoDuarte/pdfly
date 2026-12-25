package app.pdfly.core.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.pdfly.core.domain.ToolOutput
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class DocItem(val file: File, val name: String, val isFolder: Boolean, val size: Long, val modified: Long)
class InvalidNameException : IOException()

/** The documents the app keeps. The disk is the only source of truth; the database holds just what is in the trash. */
@Singleton
class DocumentStore @Inject constructor(@ApplicationContext private val context: Context, private val trash: TrashDao) {
    val root = File(context.filesDir, "PDFly").apply { mkdirs() }
    private val bin = File(context.filesDir, "trash").apply { mkdirs() }
    private val version = MutableStateFlow(0)

    /** Runs again after each change made through this class. */
    private fun <T> live(body: suspend () -> T): Flow<T> = version.map { withContext(Dispatchers.IO) { body() } }
    private suspend fun <T> change(body: suspend () -> T): T = withContext(Dispatchers.IO) { body() }.also { version.value++ }

    fun list(folder: File, query: String = ""): Flow<List<DocItem>> = live {
        require(inside(folder))
        val found = if (query.isBlank()) folder.listFiles().orEmpty().asSequence()
        else folder.walkTopDown().drop(1).filter { it.name.contains(query.trim(), ignoreCase = true) }
        found.map(::item).sortedWith(compareByDescending<DocItem> { it.isFolder }.thenByDescending { it.modified }).toList()
    }

    fun recent(count: Int): Flow<List<DocItem>> = live {
        root.walkTopDown().filter { it.isFile }.map(::item).sortedByDescending { it.modified }.take(count).toList()
    }

    fun folders(): Flow<List<File>> = live { root.walkTopDown().filter { it.isDirectory }.toList() }

    suspend fun createFolder(parent: File, name: String): File = change {
        require(inside(parent))
        val folder = File(parent, clean(name))
        if (!folder.mkdir()) throw InvalidNameException()
        folder
    }

    suspend fun rename(file: File, name: String): File = change {
        require(inside(file) && file != root)
        val extension = if (file.isFile) "." + file.extension else ""
        val target = File(file.parentFile, clean(name.removeSuffix(extension)) + extension)
        if (target != file && (target.exists() || !file.renameTo(target))) throw InvalidNameException()
        target
    }

    suspend fun move(file: File, folder: File): File = change {
        require(inside(file) && inside(folder) && file != root)
        if (folder.canonicalFile.startsWith(file.canonicalFile)) throw InvalidNameException()
        val target = free(folder, file.name)
        Files.move(file.toPath(), target.toPath()); target
    }

    /** Takes over a finished result. It shows up whole or not at all. */
    suspend fun publish(output: ToolOutput, folder: File = root): File = change {
        require(inside(folder))
        val target = free(folder, clean(output.name))
        Files.move(output.file.toPath(), target.toPath())
        target.setLastModified(System.currentTimeMillis())
        target
    }

    /** Copies something shared or picked to [dir], because access to the original may end at any time. */
    suspend fun import(uri: Uri, dir: File): File = withContext(Dispatchers.IO) {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment ?: "PDFly.pdf"
        dir.mkdirs()
        val target = free(dir, runCatching { clean(name) }.getOrDefault("PDFly.pdf"))
        try {
            (context.contentResolver.openInputStream(uri) ?: throw IOException("No access")).use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) { target.delete(); throw e }
        target
    }

    fun trashed(): Flow<List<TrashEntry>> = trash.all()

    suspend fun moveToTrash(files: Collection<File>): List<String> = change {
        files.map { file ->
            require(inside(file) && file != root)
            val entry = TrashEntry(UUID.randomUUID().toString(), file.name, file.parentFile!!.relativeTo(root).path, file.isDirectory, System.currentTimeMillis())
            // The record comes first: a crash in between leaves a record without a file, never a lost file.
            trash.insert(entry)
            Files.move(file.toPath(), File(bin, entry.id).toPath())
            entry.id
        }
    }

    suspend fun restore(id: String): File = change {
        val entry = trash.get(id) ?: throw IOException("Not in the trash")
        val folder = File(root, entry.folder).apply { mkdirs() }
        val target = free(folder, entry.name)
        Files.move(File(bin, id).toPath(), target.toPath())
        trash.delete(id)
        target
    }

    suspend fun deleteForever(id: String) = change { File(bin, id).deleteRecursively(); trash.delete(id) }

    /** [days] of 0 keeps everything until the person empties the trash. */
    suspend fun purge(days: Int, now: Long = System.currentTimeMillis()) {
        if (days <= 0) return
        trash.olderThan(now - TimeUnit.DAYS.toMillis(days.toLong())).forEach { deleteForever(it.id) }
    }

    private fun item(file: File) = DocItem(file, file.name, file.isDirectory, if (file.isFile) file.length() else 0, file.lastModified())
    private fun inside(file: File) = file.canonicalFile.startsWith(root.canonicalFile)

    private fun clean(name: String): String {
        val text = name.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().trimEnd('.')
        if (text.isEmpty() || text.startsWith(".")) throw InvalidNameException()
        if (text.length <= 120) return text
        val extension = text.substringAfterLast('.', "").takeIf { it.length in 1..5 }
        return if (extension == null) text.take(120) else text.take(119 - extension.length) + "." + extension
    }

    private fun free(folder: File, name: String): File {
        val base = name.substringBeforeLast('.'); val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        return generateSequence(1) { it + 1 }.map { File(folder, if (it == 1) name else "$base ($it)$extension") }.first { !it.exists() }
    }
}
