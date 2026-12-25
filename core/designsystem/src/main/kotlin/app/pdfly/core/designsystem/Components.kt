package app.pdfly.core.designsystem

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp

/** The glyph on a sheet of its group color. */
@Composable
fun ToolTile(tool: Tool, modifier: Modifier = Modifier, progress: () -> Float = { 1f }) {
    val tint = tool.group.tint()
    Box(modifier.clip(MaterialTheme.shapes.medium).background(tint.container).padding(8.dp)) { ToolGlyph(tool, Modifier.fillMaxSize(), tint.ink, progress) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
        actions = actions,
    )
}

/** Loads a page when it shows up and keeps its place while it loads. */
@Composable
fun PageImage(index: Int, ratio: Float, modifier: Modifier = Modifier, key: Any? = null, load: suspend (Int) -> Bitmap?) {
    var bitmap by remember(index) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(index, key) { load(index)?.let { bitmap = it } }
    val label = stringResource(R.string.page_n, index + 1)
    Box(modifier.aspectRatio(ratio).background(Color.White).semantics { contentDescription = label; role = Role.Image }) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    }
}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, wrong: Boolean = false, modifier: Modifier = Modifier) {
    var shown by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = true, isError = wrong, label = { Text(stringResource(R.string.password)) },
        supportingText = if (wrong) { { Text(stringResource(R.string.password_wrong)) } } else null,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = { IconToggleButton(shown, { shown = it }) { Icon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, stringResource(R.string.password_show)) } },
    )
}

@Composable
fun TextDialog(title: String, label: String, start: String, error: String?, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(start) }
    AlertDialog(
        onDismiss, { TextButton({ onConfirm(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } }, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(label) }, isError = error != null, supportingText = error?.let { { Text(it) } }) },
    )
}

@Composable
fun EmptyState(tool: Tool, title: String, detail: String?, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val play by rememberGlyphProgress(true, 150)
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToolTile(tool, Modifier.size(120.dp)) { play }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (detail != null) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        action()
    }
}

/** "Just now", "5 minutes ago" or a date. */
@Composable
fun ago(time: Long): String {
    val now = remember(time) { System.currentTimeMillis() }
    return if (now - time < android.text.format.DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.just_now)
    else android.text.format.DateUtils.getRelativeTimeSpanString(time, now, android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
}
