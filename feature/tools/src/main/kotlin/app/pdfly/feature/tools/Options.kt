package app.pdfly.feature.tools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import app.pdfly.core.model.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(items: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items.forEach { (value, name) -> FilterChip(selected == value, { onSelect(value) }, { Text(stringResource(name)) }) } }
}

@Composable
private fun Toggle(text: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(text), Modifier.weight(1f).padding(end = 16.dp)); Switch(checked, null)
    }
}

@Composable
private fun Field(value: String, label: Int, hint: Int? = null, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(stringResource(label)) }, placeholder = hint?.let { { Text(stringResource(it)) } }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

/** Keeps what was typed, comma or point, and hands over bytes. */
@Composable
private fun MegabyteField(onChange: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Field(text, R.string.opt_max, keyboard = KeyboardType.Decimal) { typed -> text = typed; onChange(((typed.replace(',', '.').toDoubleOrNull() ?: 0.0) * 1024 * 1024).toLong()) }
}

private val papers = listOf(PaperSize.A4 to R.string.paper_a4, PaperSize.LETTER to R.string.paper_letter, PaperSize.OFICIO to R.string.paper_oficio, PaperSize.LEGAL to R.string.paper_legal)

@Composable
internal fun Options(spec: ToolSpec, onChange: (ToolSpec) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (spec) {
            is ToolSpec.Split -> {
                Choice(listOf(0 to R.string.split_each, 1 to R.string.split_ranges, 2 to R.string.split_size, 3 to R.string.split_marks, 4 to R.string.split_text, 5 to R.string.split_half),
                    when (spec.mode) { SplitMode.EveryPage -> 0; is SplitMode.Ranges -> 1; is SplitMode.MaxSize -> 2; SplitMode.Bookmarks -> 3; is SplitMode.ByText -> 4; SplitMode.InHalf -> 5 }) {
                    onChange(ToolSpec.Split(when (it) { 1 -> SplitMode.Ranges(""); 2 -> SplitMode.MaxSize(0); 3 -> SplitMode.Bookmarks; 4 -> SplitMode.ByText(""); 5 -> SplitMode.InHalf; else -> SplitMode.EveryPage }))
                }
                when (val mode = spec.mode) {
                    is SplitMode.Ranges -> Field(mode.spec, R.string.split_ranges, R.string.opt_pages_hint) { onChange(ToolSpec.Split(SplitMode.Ranges(it))) }
                    is SplitMode.ByText -> Field(mode.text, R.string.split_text_hint) { onChange(ToolSpec.Split(SplitMode.ByText(it))) }
                    is SplitMode.MaxSize -> MegabyteField { onChange(ToolSpec.Split(SplitMode.MaxSize(it))) }
                    else -> Unit
                }
            }
            is ToolSpec.Interleave -> Toggle(R.string.opt_reverse, spec.reverseOthers) { onChange(spec.copy(reverseOthers = it)) }
            is ToolSpec.Rotate -> {
                Choice(listOf(-90 to R.string.turn_left, 90 to R.string.turn_right, 180 to R.string.turn_half), spec.degrees) { onChange(spec.copy(degrees = it)) }
                Field(spec.pages, R.string.opt_pages, R.string.opt_pages_hint) { onChange(spec.copy(pages = it)) }
            }
            is ToolSpec.Crop -> Text(stringResource(R.string.crop_auto))
            is ToolSpec.Resize -> {
                Choice(papers, spec.paper) { onChange(spec.copy(paper = it)) }
                Choice(listOf(Orientation.AUTO to R.string.orient_auto, Orientation.PORTRAIT to R.string.orient_portrait, Orientation.LANDSCAPE to R.string.orient_landscape), spec.orientation) { onChange(spec.copy(orientation = it)) }
            }
            is ToolSpec.Mirror -> { Toggle(R.string.mirror_h, spec.horizontal) { onChange(spec.copy(horizontal = it)) }; Toggle(R.string.mirror_v, spec.vertical) { onChange(spec.copy(vertical = it)) } }
            is ToolSpec.NUp -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (n in listOf(2, 4, 6, 9, 16)) FilterChip(spec.perSheet == n, { onChange(spec.copy(perSheet = n)) }, { Text("$n") }) }
                Choice(papers, spec.paper) { onChange(spec.copy(paper = it)) }
                Toggle(R.string.nup_lines, spec.lines) { onChange(spec.copy(lines = it)) }
            }
            is ToolSpec.Watermark -> {
                Field(spec.text, R.string.wm_text) { onChange(spec.copy(text = it)) }
                Text(stringResource(R.string.wm_opacity)); Slider(spec.opacity, { onChange(spec.copy(opacity = it)) }, valueRange = .1f..1f)
                Toggle(R.string.wm_angle, spec.angle != 0f) { onChange(spec.copy(angle = if (it) 45f else 0f)) }
            }
            is ToolSpec.PageNumbers -> {
                val total = stringResource(R.string.num_total_format)
                Choice(listOf(HAlign.LEFT to R.string.opt_left, HAlign.CENTER to R.string.opt_center, HAlign.RIGHT to R.string.opt_right), spec.align) { onChange(spec.copy(align = it)) }
                Choice(listOf(false to R.string.num_plain, true to R.string.num_total), "{total}" in spec.format) { onChange(spec.copy(format = if (it) total else "{pagina}")) }
                var first by rememberSaveable { mutableStateOf(spec.start.toString()) }
                Field(first, R.string.num_start, keyboard = KeyboardType.Number) { typed -> first = typed.filter(Char::isDigit).take(6); onChange(spec.copy(start = first.toIntOrNull() ?: 1)) }
            }
            is ToolSpec.Metadata -> {
                Field(spec.title.orEmpty(), R.string.meta_title) { onChange(spec.copy(title = it)) }; Field(spec.author.orEmpty(), R.string.meta_author) { onChange(spec.copy(author = it)) }
                Field(spec.subject.orEmpty(), R.string.meta_subject) { onChange(spec.copy(subject = it)) }; Field(spec.keywords.orEmpty(), R.string.meta_keywords) { onChange(spec.copy(keywords = it)) }
                Text(stringResource(R.string.meta_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            is ToolSpec.Compress -> {
                val levels = listOf(Triple(CompressLevel.LOW, R.string.comp_low, R.string.comp_low_d), Triple(CompressLevel.MEDIUM, R.string.comp_medium, R.string.comp_medium_d), Triple(CompressLevel.HIGH, R.string.comp_high, R.string.comp_high_d))
                AnimatedVisibility(spec.targetBytes == null) {
                    Column(Modifier.selectableGroup()) {
                        for ((level, name, detail) in levels) Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).selectable(spec.level == level, role = Role.RadioButton) { onChange(spec.copy(level = level)) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(spec.level == level, null); Spacer(Modifier.width(14.dp))
                            Column { Text(stringResource(name), style = MaterialTheme.typography.titleSmall); Text(stringResource(detail), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                Toggle(R.string.comp_target, spec.targetBytes != null) { onChange(spec.copy(targetBytes = if (it) 0 else null)) }
                if (spec.targetBytes != null) MegabyteField { onChange(spec.copy(targetBytes = it)) }
            }
            is ToolSpec.Protect -> { PasswordField(spec.password, { onChange(ToolSpec.Protect(it)) }); Text(stringResource(R.string.password_note), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            is ToolSpec.ImagesToPdf -> {
                Choice(listOf<Pair<PaperSize?, Int>>(null to R.string.paper_fit) + papers, spec.paper) { onChange(spec.copy(paper = it)) }
                Toggle(R.string.images_margin, spec.margin > 0) { onChange(spec.copy(margin = if (it) 28f else 0f)) }
            }
            else -> Unit
        }
    }
}

private fun ToolSpec.tool() = stepTools.first { it.start()!!::class == this::class }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StepsEditor(steps: List<ToolSpec>, onChange: (List<ToolSpec>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (steps.isEmpty()) Text(stringResource(R.string.flow_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        steps.forEachIndexed { i, step ->
            val tool = step.tool(); val name = stringResource(tool.title)
            key(tool) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ToolTile(tool, Modifier.size(48.dp)); Text(name, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall)
                    fun move(by: Int) = onChange(steps.toMutableList().apply { add(i + by, removeAt(i)) })
                    IconButton({ move(-1) }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.move_up, name)) }
                    IconButton({ move(1) }, enabled = i < steps.lastIndex) { Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.move_down, name)) }
                    IconButton({ onChange(steps.filterIndexed { n, _ -> n != i }) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_item, name)) }
                }
                Options(step) { changed -> onChange(steps.mapIndexed { n, old -> if (n == i) changed else old }) }
                HorizontalDivider()
            }
        }
        Text(stringResource(R.string.flow_add), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stepTools.filter { tool -> steps.none { it.tool() == tool } }.forEach { tool -> AssistChip({ onChange(steps + tool.start()!!) }, { Text(stringResource(tool.title)) }) }
        }
    }
}
