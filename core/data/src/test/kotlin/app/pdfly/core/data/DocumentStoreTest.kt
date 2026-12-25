package app.pdfly.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pdfly.core.domain.ToolOutput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class DocumentStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, PdflyDatabase::class.java).build()
    private val store = DocumentStore(context, database.trash())
    @After fun close() = database.close()

    private suspend fun add(name: String, text: String = name, folder: File = store.root) =
        store.publish(ToolOutput(File.createTempFile("tmp", null, context.cacheDir).apply { writeText(text) }, name), folder)

    @Test fun `publishing never overwrites`() = runTest {
        val a = add("a.pdf", "1"); val b = add("a.pdf", "2")
        assertEquals("a (2).pdf", b.name); assertEquals("1", a.readText()); assertEquals("2", b.readText())
    }

    @Test fun `restores to the original folder, even when it is gone or the name was taken`() = runTest {
        val folder = store.createFolder(store.root, "Notas"); val file = add("n.pdf", folder = folder)
        val id = store.moveToTrash(listOf(file)).single()
        assertFalse(file.exists()); assertEquals("n.pdf", store.trashed().first().single().name)
        folder.deleteRecursively()
        assertEquals(file, store.restore(id)); assertEquals("n.pdf", file.readText()); assertTrue(store.trashed().first().isEmpty())
        val again = store.moveToTrash(listOf(file)).single(); add("n.pdf", "novo", folder)
        assertEquals("n (2).pdf", store.restore(again).name); assertEquals("novo", file.readText())
    }

    @Test fun `purges only what passed the retention`() = runTest {
        store.moveToTrash(listOf(add("a.pdf")))
        store.purge(30); assertEquals(1, store.trashed().first().size)
        val later = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(31)
        store.purge(0, later); assertEquals(1, store.trashed().first().size)
        store.purge(30, later); assertTrue(store.trashed().first().isEmpty())
        assertTrue(File(context.filesDir, "trash").list()!!.isEmpty())
    }

    @Test fun `names cannot escape the folder`() = runTest {
        assertEquals(store.root, add("..\\..//x.pdf".trimStart('.')).parentFile)
        for (bad in listOf("", "  ", "..", ".oculto")) assertThrows(bad, InvalidNameException::class.java) { kotlinx.coroutines.runBlocking { store.createFolder(store.root, bad) } }
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { store.moveToTrash(listOf(context.cacheDir)) } }
    }

    @Test fun `renames, moves and searches`() = runTest {
        val folder = store.createFolder(store.root, "Casa"); val sub = store.createFolder(folder, "Sub")
        val file = store.rename(add("a.pdf"), "Conta de luz"); assertEquals("Conta de luz.pdf", file.name)
        store.move(file, sub)
        assertEquals("Conta de luz.pdf", store.list(store.root, "LUZ").first().single().name)
        assertThrows(InvalidNameException::class.java) { kotlinx.coroutines.runBlocking { store.move(folder, sub) } }
    }
}
