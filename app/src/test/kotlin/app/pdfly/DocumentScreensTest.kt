package app.pdfly

import android.content.Context
import android.graphics.*
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.Tool
import app.pdfly.core.domain.ToolOutput
import app.pdfly.core.model.*
import app.pdfly.core.pdf.*
import app.pdfly.core.vision.*
import app.pdfly.core.work.*
import app.pdfly.feature.home.*
import app.pdfly.feature.scanner.*
import app.pdfly.feature.tools.*
import app.pdfly.feature.viewer.*
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

/** Screens that show real files. The pictures go to build/screens too. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi")
class DocumentScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, PdflyDatabase::class.java).allowMainThreadQueries().build()
    private val store = DocumentStore(context, database.trash())
    private val files = PdfFiles(context)
    @After fun close() = database.close()

    private fun pdf(name: String = "Contrato.pdf") = tmp.newFile(name).also { file ->
        PDDocument().use { d ->
            for (n in 1..5) { val page = PDPage(PDRectangle.A4).also(d::addPage); PDPageContentStream(d, page).use { c ->
                c.beginText(); c.setFont(PDType1Font.HELVETICA_BOLD, 28f); c.newLineAtOffset(70f, 740f); c.showText("Contract, part $n"); c.endText()
                for (i in 0..17) { c.setNonStrokingColor(.6f, .62f, .66f); c.addRect(70f, 690f - i * 26, 450f - i % 4 * 50, 9f); c.fill() }
            } }
            d.save(file)
        }
    }
    private fun publish(name: String) = runBlocking { store.publish(ToolOutput(pdf(name), name)) }
    private fun has(text: String) = { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    /** Lets the main thread work while waiting, which waitUntil does not do when nothing is being drawn. */
    private fun await(done: () -> Boolean) = rule.waitUntil(20_000) { shadowOf(android.os.Looper.getMainLooper()).idle(); done() }
    private fun settle() { repeat(8) { Thread.sleep(150); rule.waitForIdle() } }

    @Test fun files() {
        publish("Contrato de aluguel.pdf"); publish("Recibo de outubro.pdf"); runBlocking { store.createFolder(store.root, "Casa") }
        val model = FilesViewModel(store, SavedStateHandle(), context)
        rule.shoot("files", ready = has("Contrato de aluguel")) { FilesRoute({}, {}, {}, model) }
        rule.onAllNodesWithContentDescription("Mais opções", substring = true).onFirst().assertExists()
    }
    @Test fun filesEmpty() = FilesViewModel(store, SavedStateHandle(), context).let { model -> rule.shoot("files_empty", true) { FilesRoute({}, {}, {}, model) }; settle(); rule.keep("files_empty") }
    @Test fun trashRestoresInOneTap() {
        val file = publish("Recibo de outubro.pdf"); runBlocking { store.moveToTrash(listOf(file)) }; assertFalse(file.exists())
        val model = TrashViewModel(store, SettingsStore(context))
        rule.shoot("trash", ready = has("Recibo")) { TrashRoute({}, model) }
        rule.onNodeWithText("Restaurar").performClick()
        rule.waitUntil(10_000) { file.exists() }
    }
    @Test fun viewer() {
        val model = ViewerViewModel(SavedStateHandle(mapOf("path" to pdf().path)), store, files, PdfBoxPageRasterizer(), context)
        rule.shoot("viewer", ready = { model.state.value.pages != null }) { ViewerRoute({}, { _, _ -> }, model) }
        settle(); rule.keep("viewer")
    }
    private fun edit(name: String, tool: Tool, spec: ToolSpec, signature: String? = null) {
        val file = pdf(); val previews = PagePreviews(PdfBoxPageRasterizer(), file)
        rule.shoot(name) { ToolScreen(ToolState(tool, listOf(Picked(file, file.name, 5)), spec = spec, previews = previews, signature = signature), ToolActions()) }
        settle(); rule.keep(name)
    }
    @Test fun organize() = edit("edit_organize", Tool.ORGANIZE, Tool.ORGANIZE.startForTest())
    @Test fun crop() = edit("edit_crop", Tool.CROP, Tool.CROP.startForTest())
    @Test fun redact() = edit("edit_redact", Tool.REDACT, Tool.REDACT.startForTest())
    @Test fun stamp() = edit("edit_sign", Tool.SIGN, Tool.SIGN.startForTest())
    @Test fun done() = rule.shoot("tool_done") { ToolScreen(ToolState(Tool.COMPRESS, listOf(Picked(pdf(), "Contrato.pdf", 5)), job = JobState.Done(listOf(pdf("Contrato (comprimido).pdf")), emptySet())), ToolActions()) }
    @Test fun failed() = rule.shoot("tool_failed", true) { ToolScreen(ToolState(Tool.COMPRESS, listOf(Picked(pdf(), "Contrato.pdf", 5)), spec = ToolSpec.Compress(), job = JobState.Failed(null)), ToolActions()) }

    // ---- scanner
    private val quad = Quad(Spot(.18f, .12f), Spot(.83f, .17f), Spot(.9f, .88f), Spot(.1f, .82f))
    private fun photo(): Bitmap {
        val b = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(112, 84, 62))
        c.concat(Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, 400f, 0f, 400f, 560f, 0f, 560f), 0, quad.corners.flatMap { listOf(it.x * 900, it.y * 1200) }.toFloatArray(), 0, 4) })
        c.drawRect(0f, 0f, 400f, 560f, Paint().apply { shader = LinearGradient(0f, 0f, 400f, 0f, Color.rgb(168, 164, 150), Color.rgb(232, 230, 220), Shader.TileMode.CLAMP) })
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 40, 70); textSize = 26f }
        c.drawText("Recibo", 40f, 60f, ink); ink.textSize = 13f
        for (i in 0..14) c.drawText("Item ${i + 1}, pago em dinheiro, valor conferido", 40f, 110f + i * 28, ink)
        c.drawCircle(300f, 470f, 34f, Paint().apply { color = Color.argb(150, 130, 80, 30) })
        return b
    }
    private fun page(name: String, tab: Int, page: ScanPage) {
        val photo = photo()
        rule.shoot(name) { PageEditor(page, 0, 3, PageActions(photo = { _, _ -> photo }, preview = { p, _ -> ScanImages.render(photo, p) }), tab) }
        settle(); rule.keep(name)
    }
    @Test fun scanEdges() = page("scan_edges", 0, ScanPage("x", quad))
    @Test fun scanLook() = page("scan_look", 1, ScanPage("x", quad))
    @Test fun scanCleaned() = page("scan_clean", 2, ScanPage("x", quad, patches = listOf(Patch(listOf(Spot(.68f, .84f), Spot(.82f, .84f)), .22f))))

    @Test fun scannerKeepsPagesAndDrafts() {
        val scans = ScanStore(context)
        val model = ScannerViewModel(scans, store, Jobs(context), context)
        rule.shoot("scan_start") { ScannerRoute({}, {}, model) }
        rule.onNodeWithText("Permitir câmera").assertExists()
        repeat(2) { n -> model.captured(photo()); await { model.state.value.draft.pages.size == n + 1 } }
        settle(); rule.keep("scan_pages")
        val pages = model.state.value.draft.pages
        assertTrue(pages[0].quad != Quad.FULL)
        await { scans.drafts().singleOrNull()?.pages?.size == 2 }
        pages.forEach { assertTrue(scans.photo(model.state.value.draft.id, it).exists()) }
        rule.onNodeWithContentDescription("Página 1").performClick()
        rule.onNodeWithText("Cinza").performClick()
        assertEquals(ScanFilter.GRAY, model.state.value.draft.pages[0].filter)
    }
}
private fun Tool.startForTest(): ToolSpec = when (this) {
    Tool.ORGANIZE -> ToolSpec.Organize(List(5) { PageSlot(it) }); Tool.CROP -> ToolSpec.Crop(all = FracRect(.08f, .08f, .92f, .7f)); Tool.REDACT -> ToolSpec.Redact(mapOf(0 to listOf(FracRect(.1f, .3f, .7f, .38f)))); else -> ToolSpec.Stamp(listOf(StampItem(0, FracRect(.2f, .7f, .7f, .76f), "Lucas Duarte")))
}
