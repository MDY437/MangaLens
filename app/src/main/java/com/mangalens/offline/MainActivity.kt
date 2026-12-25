package com.mangalens.offline

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mangalens.offline.pipeline.ModelSlot
import com.mangalens.offline.ui.screens.BatchQueueScreen
import com.mangalens.offline.ui.screens.EditorScreen
import com.mangalens.offline.ui.screens.GlossaryScreen
import com.mangalens.offline.ui.screens.HomeScreen
import com.mangalens.offline.ui.screens.ModelsScreen
import com.mangalens.offline.ui.screens.QaDiagnosticsScreen
import com.mangalens.offline.ui.screens.SettingsScreen
import com.mangalens.offline.ui.state.MainViewModel
import com.mangalens.offline.ui.theme.MangaColors
import com.mangalens.offline.ui.theme.MangaLensTheme

private enum class AppRoute(
    val route: String,
    val labelAr: String,
    val labelEn: String,
    val icon: ImageVector
) {
    HOME("home", "الرئيسية", "Home", Icons.Rounded.Home),
    EDITOR("editor", "المحرر", "Editor", Icons.Rounded.AutoAwesomeMotion),
    BATCH("batch", "الدفعات", "Batch", Icons.Rounded.BurstMode),
    GLOSSARY("glossary", "القاموس", "Glossary", Icons.Rounded.Book),
    MODELS("models", "النماذج", "Models", Icons.Rounded.Memory),
    QA("qa", "الجودة", "QA", Icons.Rounded.VerifiedUser),
    SETTINGS("settings", "الإعدادات", "Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingShareIntent(intent)

        setContent {
            MangaLensTheme {
                MangaLensRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (uri != null) {
                    viewModel.enqueueBatchUris(listOf(uri))
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (!uris.isNullOrEmpty()) {
                    viewModel.enqueueBatchUris(uris)
                }
            }
        }
    }
}

@Composable
private fun MangaLensRoot(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val glossary by viewModel.glossary.collectAsState()
    val modelStatuses by viewModel.modelStatuses.collectAsState()
    val modelDownloads by viewModel.modelDownloads.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val layoutDir = if (settings.uiArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    val singleImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.processSingleUri(uri) {
                navController.navigate(AppRoute.EDITOR.route) { launchSingleTop = true }
            }
        }
    }

    val batchImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.enqueueBatchUris(uris)
            navController.navigate(AppRoute.BATCH.route) { launchSingleTop = true }
        }
    }

    var pendingModelSlot by remember { mutableStateOf<ModelSlot?>(null) }
    val modelPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val slot = pendingModelSlot
        if (uri != null && slot != null) {
            viewModel.importModel(slot, uri)
        }
        pendingModelSlot = null
    }

    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route ?: AppRoute.HOME.route

    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
        Scaffold(
            containerColor = MangaColors.InkBg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar(containerColor = MangaColors.SurfaceCard) {
                    val primaryTabs = listOf(
                        AppRoute.HOME,
                        AppRoute.EDITOR,
                        AppRoute.BATCH,
                        AppRoute.GLOSSARY,
                        AppRoute.MODELS,
                        AppRoute.SETTINGS
                    )
                    primaryTabs.forEach { tab ->
                        val selected = currentRoute == tab.route ||
                            (tab == AppRoute.MODELS && currentRoute == AppRoute.QA.route)
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    launchSingleTop = true
                                    popUpTo(AppRoute.HOME.route) { saveState = true }
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = {
                                Text(
                                    text = if (settings.uiArabic) tab.labelAr else tab.labelEn,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MangaColors.CyanPrimary,
                                selectedTextColor = MangaColors.CyanPrimary,
                                unselectedIconColor = MangaColors.TextSecondary,
                                unselectedTextColor = MangaColors.TextSecondary,
                                indicatorColor = MangaColors.CyanPrimary.copy(alpha = 0.14f)
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                NavHost(navController = navController, startDestination = AppRoute.HOME.route) {
                    composable(AppRoute.HOME.route) {
                        HomeScreen(
                            uiState = uiState,
                            settings = settings,
                            onPickSingleImage = { singleImagePicker.launch(arrayOf("image/*")) },
                            onPickBatchImages = { batchImagePicker.launch(arrayOf("image/*")) },
                            onRunDemoPage = {
                                viewModel.runDemoPage {
                                    navController.navigate(AppRoute.EDITOR.route) { launchSingleTop = true }
                                }
                            },
                            onOpenProject = { id ->
                                viewModel.openSavedProject(id) {
                                    navController.navigate(AppRoute.EDITOR.route) { launchSingleTop = true }
                                }
                            },
                            onDeleteProject = viewModel::deleteProject,
                            onOpenQa = { navController.navigate(AppRoute.QA.route) },
                            onOpenModels = { navController.navigate(AppRoute.MODELS.route) }
                        )
                    }
                    composable(AppRoute.EDITOR.route) {
                        EditorScreen(
                            editor = uiState.editor,
                            settings = settings,
                            onSplitChange = viewModel::updateSplitFraction,
                            onSelectLayer = viewModel::selectLayer,
                            onToggleOverlays = viewModel::toggleOverlays,
                            onUpdateLayer = viewModel::updateLayer,
                            onRetryLayer = viewModel::retryLayer,
                            onShareImage = viewModel::shareCurrentImage,
                            onShareJson = viewModel::shareCurrentJson,
                            onRunDemoPage = {
                                viewModel.runDemoPage {}
                            }
                        )
                    }
                    composable(AppRoute.BATCH.route) {
                        BatchQueueScreen(
                            uiState = uiState,
                            settings = settings,
                            onPickBatchImages = { batchImagePicker.launch(arrayOf("image/*")) },
                            onEnqueueDemoBatch = { viewModel.enqueueDemoBatch(3) },
                            onCancelBatch = viewModel::cancelBatch,
                            onClearFinished = viewModel::clearFinishedBatch,
                            onOpenProject = { id ->
                                viewModel.openSavedProject(id) {
                                    navController.navigate(AppRoute.EDITOR.route) { launchSingleTop = true }
                                }
                            }
                        )
                    }
                    composable(AppRoute.GLOSSARY.route) {
                        GlossaryScreen(
                            entries = glossary,
                            settings = settings,
                            onAdd = viewModel::addGlossary,
                            onToggleLock = viewModel::toggleGlossaryLock,
                            onDelete = viewModel::deleteGlossary,
                            onResetDefaults = viewModel::resetGlossaryDefaults
                        )
                    }
                    composable(AppRoute.MODELS.route) {
                        ModelsScreen(
                            uiState = uiState,
                            modelStatuses = modelStatuses,
                            downloadStates = modelDownloads,
                            settings = settings,
                            onDownloadModel = viewModel::downloadModel,
                            onCancelDownload = viewModel::cancelModelDownload,
                            onImportModel = { slot ->
                                pendingModelSlot = slot
                                modelPicker.launch(arrayOf("*/*"))
                            },
                            onRemoveModel = viewModel::removeModel,
                            onReleaseRam = viewModel::releaseRam,
                            onClearPHashCache = viewModel::clearPHashCache
                        )
                    }
                    composable(AppRoute.QA.route) {
                        QaDiagnosticsScreen(
                            uiState = uiState,
                            settings = settings,
                            onRunQa = viewModel::runQaSuite
                        )
                    }
                    composable(AppRoute.SETTINGS.route) {
                        SettingsScreen(
                            settings = settings,
                            onUpdate = viewModel::updateSettings
                        )
                    }
                }
            }
        }
    }
}
