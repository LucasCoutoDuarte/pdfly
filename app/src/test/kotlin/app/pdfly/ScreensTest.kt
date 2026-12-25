package app.pdfly

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.MaterialTheme
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.*
import app.pdfly.core.model.*
import app.pdfly.core.work.JobState
import app.pdfly.feature.home.*
import app.pdfly.feature.tools.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the real screens and keeps the pictures in build/screens, to be looked at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val now = System.currentTimeMillis()
    private val home = HomeState(listOf(DocItem(File("Contrato de aluguel.pdf"), "Contrato de aluguel.pdf", false, 1_240_000, now - 600_000), DocItem(File("Notas de outubro.zip"), "Notas de outubro.zip", false, 8_400_000, now - 90_000_000)))

    private fun shoot(name: String, dark: Boolean = false, content: @Composable () -> Unit) = rule.shoot(name, dark, content = content)

    @Test @Config(qualifiers = "pt-rBR-w411dp-h2300dp-xhdpi") fun home() {
        var chosen: Tool? = null
        shoot("home") { HomeScreen(home, { chosen = it }, {}) }
        rule.onNodeWithText("Buscar ferramenta").performTextInput("agua")
        rule.onNodeWithText("Marca d’água").performClick()
        assertEquals(Tool.WATERMARK, chosen)
    }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi") fun homeDark() = shoot("home_dark", true) { HomeScreen(home, {}, {}) }
    @Test @Config(qualifiers = "en-w1000dp-h700dp-land-hdpi") fun homeTablet() = shoot("home_tablet") { HomeScreen(home, {}, {}) }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi", fontScale = 1.5f) fun homeLargeText() = shoot("home_large_text") { HomeScreen(home, {}, {}) }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi") fun toolEmpty() = shoot("tool_empty") { ToolScreen(ToolState(Tool.MERGE, spec = ToolSpec.Merge), ToolActions()) }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi") fun compress() {
        var ran = false
        shoot("tool_compress") { ToolScreen(ToolState(Tool.COMPRESS, listOf(Picked(File("a.pdf"), "Contrato de aluguel.pdf", 12)), spec = ToolSpec.Compress()), ToolActions(run = { ran = true })) }
        rule.onNodeWithText("Criar PDF").performClick(); assertTrue(ran)
    }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi") fun mergeNeedsTwo() {
        shoot("tool_merge") { ToolScreen(ToolState(Tool.MERGE, listOf(Picked(File("a.pdf"), "a.pdf", 1)), spec = ToolSpec.Merge), ToolActions()) }
        rule.onNodeWithText("Criar PDF").assertIsNotEnabled(); rule.onNodeWithText("Adicione pelo menos dois arquivos.").assertExists()
    }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi") fun running() = shoot("tool_running", true) { ToolScreen(ToolState(Tool.OCR, listOf(Picked(File("a.pdf"), "a.pdf", 1)), job = JobState.Running(.55f)), ToolActions()) }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi") fun settings() = shoot("settings") { SettingsScreen(Settings(), {}, {}, {}, {}) }
    @Test @Config(qualifiers = "pt-rBR-w411dp-h891dp-xhdpi") fun settingsDark() = shoot("settings_dark", true) { SettingsScreen(Settings(), {}, {}, {}, {}) }
    @OptIn(ExperimentalLayoutApi::class)
    @Test @Config(qualifiers = "pt-rBR-w600dp-h700dp-xhdpi") fun glyphsDark() = shoot("glyphs_dark", true) {
        FlowRow(Modifier.padding(androidx.compose.ui.unit.Dp(12f))) { for (tool in Tool.entries) for (t in listOf(.35f, 1f)) ToolTile(tool, Modifier.padding(androidx.compose.ui.unit.Dp(4f)).size(androidx.compose.ui.unit.Dp(76f))) { t } }
    }
    /** WCAG: 4.5 for text on what it is written on. */
    @Test fun darkTextIsReadable() {
        val pairs = mutableListOf<Triple<String, androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>>()
        rule.setContent { PdflyTheme(true) {
            val c = MaterialTheme.colorScheme
            for (s in listOf(c.surface, c.surfaceContainer, c.surfaceContainerHigh, c.surfaceContainerHighest)) { pairs += Triple("text", c.onSurface, s); pairs += Triple("quiet text", c.onSurfaceVariant, s); pairs += Triple("text button", c.primary, s) }
            pairs += Triple("primary", c.onPrimary, c.primary); pairs += Triple("main action", c.onPrimaryContainer, c.primaryContainer); pairs += Triple("selected", c.onSecondaryContainer, c.secondaryContainer)
            pairs += Triple("tertiary", c.onTertiaryContainer, c.tertiaryContainer); pairs += Triple("error", c.onErrorContainer, c.errorContainer)
            for (g in ToolGroup.entries) { val t = g.tint(); pairs += Triple(g.name, t.ink, t.container); pairs += Triple(g.name + " accent", t.accent, t.container) }
        } }
        rule.waitForIdle()
        org.junit.Assert.assertTrue(pairs.size > 20)
        for ((name, ink, paper) in pairs) {
            val a = ink.luminance() + .05f; val b = paper.luminance() + .05f
            org.junit.Assert.assertTrue("$name: ${maxOf(a, b) / minOf(a, b)}", maxOf(a, b) / minOf(a, b) >= 4.5f)
        }
    }
    /** Draws the icon as a launcher does and checks that the round shape cuts nothing of the mark. */
    @Test fun launcherIcon() {
        val icon = rule.activity.getDrawable(R.mipmap.ic_launcher) as android.graphics.drawable.AdaptiveIconDrawable
        val size = 432
        fun draw(vararg layers: android.graphics.drawable.Drawable) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b -> for (l in layers) { l.setBounds(0, 0, size, size); l.draw(android.graphics.Canvas(b)) } }
        for ((name, layer) in listOf("color" to icon.foreground, "mono" to icon.monochrome!!)) {
            val bitmap = draw(layer)
            var painted = 0
            for (y in 0 until size) for (x in 0 until size) if (bitmap.getPixel(x, y) ushr 24 > 8) {
                painted++
                org.junit.Assert.assertTrue("$name leaves the safe zone at $x,$y", kotlin.math.hypot(x - 215.5, y - 215.5) <= 33 * 4)
            }
            org.junit.Assert.assertTrue(painted > size * size / 10)
            File("build/screens/icon_$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { (if (name == "color") draw(icon.background, layer) else bitmap).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    @OptIn(ExperimentalLayoutApi::class)
    @Test @Config(qualifiers = "pt-rBR-w600dp-h700dp-xhdpi") fun glyphs() = shoot("glyphs") {
        FlowRow(Modifier.padding(androidx.compose.ui.unit.Dp(12f))) { for (tool in Tool.entries) for (t in listOf(.35f, 1f)) ToolTile(tool, Modifier.padding(androidx.compose.ui.unit.Dp(4f)).size(androidx.compose.ui.unit.Dp(76f))) { t } }
    }
}

typealias Screen = androidx.compose.ui.test.junit4.AndroidComposeTestRule<androidx.test.ext.junit.rules.ActivityScenarioRule<androidx.activity.ComponentActivity>, androidx.activity.ComponentActivity>

/** [ready] waits for pictures and files that are read away from the main thread. */
fun Screen.shoot(name: String, dark: Boolean = false, ready: (() -> Boolean)? = null, content: @Composable () -> Unit) {
    setContent { PdflyTheme(dark) { Surface(Modifier.fillMaxSize()) { content() } } }
    if (ready != null) waitUntil(20_000) { ready() }
    keep(name)
}
fun Screen.keep(name: String) {
    waitForIdle()
    val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
    val view = activity.window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
