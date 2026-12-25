package app.pdfly.core.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The mark beside the name. The red keeps its contrast on dark paper and does not follow the wallpaper colors. */
@Composable
fun Brand(modifier: Modifier = Modifier) {
    val name = stringResource(R.string.app_name)
    val red = if (LocalDark.current) Color(0xFFFF6B76) else Color(0xFFD50A22)
    Row(modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(36.dp))
        Text(buildAnnotatedString { append(name.dropLast(2)); withStyle(SpanStyle(red)) { append(name.takeLast(2)) } }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight(800))
    }
}
