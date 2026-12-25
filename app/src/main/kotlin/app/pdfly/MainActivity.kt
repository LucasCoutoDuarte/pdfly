package app.pdfly

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.navigationsuite.*
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import app.pdfly.feature.home.*
import app.pdfly.feature.scanner.ScannerRoute
import app.pdfly.feature.tools.ToolRoute
import app.pdfly.feature.viewer.ViewerRoute
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(private val store: DocumentStore, private val inbox: Inbox, settings: SettingsStore, @ApplicationContext private val context: Context) : ViewModel() {
    val settings = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val incoming = MutableStateFlow<Incoming?>(null)
    val problem = MutableStateFlow(false)

    fun receive(intent: Intent) { intent.incoming { context.contentResolver.getType(it) }?.let { incoming.value = it } }
    fun hand(uris: List<Uri>) = inbox.put(uris)
    fun read(uri: Uri, done: (File) -> Unit) {
        viewModelScope.launch {
            try { done(store.import(uri, File(context.cacheDir, "picked/" + UUID.randomUUID()))) } catch (e: CancellationException) { throw e } catch (e: Exception) { problem.value = true }
        }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // The logo stays until the saved theme is known, so no empty or wrongly colored screen shows.
        splash.setKeepOnScreenCondition { model.settings.value == null }
        if (savedInstanceState == null) model.receive(intent)
        setContent {
            val settings by model.settings.collectAsStateWithLifecycle()
            val s = settings ?: return@setContent
            val dark = when (s.theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            PdflyTheme(dark, s.wallpaperColors) { PdflyNavigation(model) }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); model.receive(intent) }
}

private enum class Tab(val route: String, val title: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    HOME("home", R.string.nav_home, Icons.Rounded.AutoAwesomeMosaic), FILES("files", R.string.nav_files, Icons.Rounded.FolderOpen), SETTINGS("settings", R.string.nav_settings, Icons.Rounded.Tune),
}

private fun NavController.tool(tool: Tool) = navigate("tool/${tool.name}")
private fun NavController.view(file: File) = navigate("view?path=" + Uri.encode(file.path))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PdflyNavigation(model: AppViewModel) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val incoming by model.incoming.collectAsStateWithLifecycle()
    val problem by model.problem.collectAsStateWithLifecycle()
    var sending by remember { mutableStateOf<List<Uri>>(emptyList()) }
    fun use(tool: Tool, uris: List<Uri>) { model.hand(uris); nav.tool(tool) }

    LaunchedEffect(incoming) {
        when (val it = incoming) {
            is Incoming.Open -> nav.tool(it.tool)
            is Incoming.Scan -> nav.navigate("scan")
            is Incoming.Images -> use(Tool.IMAGES, it.uris)
            is Incoming.Read -> model.read(it.uri, nav::view)
            is Incoming.Pdfs -> sending = it.uris
            null -> Unit
        }
        model.incoming.value = null
    }

    val main = route == null || Tab.entries.any { it.route == route }
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            for (tab in Tab.entries) item(route == tab.route, {
                nav.navigate(tab.route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }
            }, { Icon(tab.icon, null) }, label = { Text(stringResource(tab.title)) })
        },
        layoutType = if (main) NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo()) else NavigationSuiteType.None,
    ) {
        NavHost(nav, Tab.HOME.route) {
            composable(Tab.HOME.route) {
                Scaffold(floatingActionButton = { ExtendedFloatingActionButton({ Text(stringResource(R.string.scan)) }, { Icon(Icons.Rounded.DocumentScanner, null) }, { nav.navigate("scan") }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) }, contentWindowInsets = WindowInsets(0)) { pad ->
                    Box(Modifier.padding(pad)) { HomeRoute(nav::tool, nav::view) }
                }
            }
            composable("scan") { ScannerRoute({ nav.popBackStack() }, { nav.popBackStack(); nav.view(it) }) }
            composable(Tab.FILES.route) { FilesRoute(nav::view, { sending = listOf(Uri.fromFile(it)) }, { nav.navigate("trash") }) }
            composable(Tab.SETTINGS.route) { SettingsRoute({ nav.navigate("trash") }) }
            composable("trash") { TrashRoute({ nav.popBackStack() }) }
            composable("tool/{tool}") { ToolRoute({ nav.popBackStack() }, nav::view) }
            composable("view?path={path}") { ViewerRoute({ nav.popBackStack() }, { tool, file -> use(tool, listOf(Uri.fromFile(file))) }) }
        }
    }

    if (sending.isNotEmpty()) ModalBottomSheet({ sending = emptyList() }) {
        val uris = sending
        androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) {
            item { Text(stringResource(R.string.share_title), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge) }
            if (uris.size == 1 && uris[0].scheme == "content") item { TextButton({ sending = emptyList(); model.read(uris[0], nav::view) }) { Text(stringResource(R.string.share_read)) } }
            val order = listOf(Tool.MERGE, Tool.COMPRESS) + Tool.entries.filter { it != Tool.MERGE && it != Tool.COMPRESS && !it.images }
            items(order.size) { i -> if (uris.size == 1 || order[i].many) ToolRow(order[i]) { sending = emptyList(); use(order[i], uris) } }
        }
    }
    if (problem) AlertDialog({ model.problem.value = false }, { TextButton({ model.problem.value = false }) { Text(stringResource(R.string.back)) } }, text = { Text(stringResource(R.string.view_failed)) })
}
