package com.mideyy7.retrieve.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.mideyy7.retrieve.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mideyy7.retrieve.data.Chunk
import com.mideyy7.retrieve.search.MatchTime
import com.mideyy7.retrieve.ui.about.AboutScreen
import com.mideyy7.retrieve.ui.ask.AskScreen
import com.mideyy7.retrieve.ui.document.DocumentScreen
import com.mideyy7.retrieve.ui.importer.ImportCallbacks
import com.mideyy7.retrieve.ui.importer.ImportSheet
import com.mideyy7.retrieve.ui.importer.ImportViewModel
import com.mideyy7.retrieve.ui.library.LibraryScreen
import com.mideyy7.retrieve.ui.module.ModuleScreen
import com.mideyy7.retrieve.ui.search.SearchScreen
import com.mideyy7.retrieve.ui.search.SearchViewModel
import com.mideyy7.retrieve.ui.theme.LocalModuleHues
import com.mideyy7.retrieve.ui.viewer.ViewerScreen
import kotlinx.serialization.Serializable

// Type-safe routes: Navigation Compose serialises these into the back stack, so arguments
// survive process death along with the stack itself.
@Serializable data object SearchTab
@Serializable data object AskTab
@Serializable data object LibraryTab
@Serializable data object SearchRoute
@Serializable data object AskRoute
@Serializable data object LibraryRoute
@Serializable data class ModuleRoute(val code: String)
@Serializable data object AboutRoute
@Serializable data class DocumentRoute(val id: Long)

/**
 * A place in a file, full screen: [page] for PDFs, [startMs] (>= 0) for recordings; [query] is
 * highlighted. [playMs] (>= 0) is the exact word a result matched, and starts a recording there.
 */
@Serializable data class ViewerRoute(
    val docId: Long,
    val page: Int = 0,
    val startMs: Long = -1,
    val query: String = "",
    val playMs: Long = -1,
)

private fun viewerRoute(c: Chunk, query: String) =
    ViewerRoute(c.docId, c.page ?: 0, c.startMs ?: -1, query, playMs = MatchTime.of(c, query) ?: -1)

private enum class Tab(val label: String, val graph: Any, val icon: @Composable () -> Unit) {
    Search("Search", SearchTab, { Icon(Icons.Filled.Search, contentDescription = null) }),
    Ask("Ask", AskTab, { Icon(painterResource(R.drawable.ic_sparkle), contentDescription = null) }),
    Library("Library", LibraryTab, { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) }),
}

/**
 * Bottom bar with one nested graph per tab. Switching tabs saves and restores each tab's back
 * stack (the standard multiple-back-stacks setup), so leaving the Library mid-way through a module
 * and coming back lands on the same page.
 */
@Composable
fun RetrieveApp() {
    val nav = rememberNavController()
    // Scoped to the Activity (this composable sits outside the NavHost), so other screens can hand
    // Search a query through [openSearch] and the query outlives tab switches.
    val searchVm: SearchViewModel = viewModel()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination

    // Importing can start from the Library, a module or one week; the sheet is shared.
    val importVm: ImportViewModel = viewModel()
    val draft by importVm.draft.collectAsStateWithLifecycle()
    val existingModules by importVm.existingModules.collectAsStateWithLifecycle()
    val importMessage by importVm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    // Storage Access Framework: the system file picker. We get content:// URIs, not file paths,
    // and no storage permission is needed.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importVm.onFilesPicked(uris)
    }

    // PDFs, lecture audio, and lecture captions (.vtt) exported from the video portal. Android's media index often
    // types .vtt as application/octet-stream (seen on the test tablet), so allow that too; the
    // import sheet decides by file extension.
    val fileTypes = arrayOf("application/pdf", "audio/*", "text/vtt", "application/octet-stream")
    // Android 13+ needs permission for the indexing progress notification. Asked once, just before
    // the first import (when it's clear why); the picker opens whatever the answer, and indexing
    // works without it, only without the notification.
    val context = LocalContext.current
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { picker.launch(fileTypes) }

    fun startImport(module: String?, week: Int?) {
        importVm.prepare(module, week)
        val needsAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsk) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else picker.launch(fileTypes)
    }

    LaunchedEffect(importMessage) {
        importMessage?.let {
            snackbar.showSnackbar(it)
            importVm.messageShown()
        }
    }

    /** Folders are queries: a module or week opens Search with its filter typed in. */
    fun openSearch(query: String) {
        searchVm.onQueryChange(query)
        nav.switchTab(Tab.Search)
    }

    val moduleHues by searchVm.moduleHues.collectAsStateWithLifecycle()

    CompositionLocalProvider(LocalModuleHues provides moduleHues) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                // The viewer is full screen: more room for the slide.
                if (current?.hasRoute(ViewerRoute::class) != true) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    Tab.entries.forEach { t ->
                        val selected = current?.hierarchy?.any { it.hasRoute(t.graph::class) } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { if (selected) nav.popToTabRoot(t) else nav.switchTab(t) },
                            icon = t.icon,
                            label = { Text(t.label) },
                        )
                    }
                }
            },
        ) { padding ->
            NavHost(nav, startDestination = SearchTab, modifier = Modifier.padding(padding)) {
                navigation<SearchTab>(startDestination = SearchRoute) {
                    composable<SearchRoute> {
                        SearchScreen(
                            onOpenResult = { r, q ->
                                nav.navigate(viewerRoute(r.hit.chunk, q))
                            },
                            onImport = { startImport(null, null) },
                            vm = searchVm,
                        )
                    }
                }
                navigation<AskTab>(startDestination = AskRoute) {
                    composable<AskRoute> {
                        AskScreen(
                            onOpenSource = { s, q ->
                                nav.navigate(viewerRoute(s.hit.chunk, q))
                            },
                            onSearchInstead = ::openSearch,
                        )
                    }
                }
                navigation<LibraryTab>(startDestination = LibraryRoute) {
                    composable<LibraryRoute> {
                        LibraryScreen(
                            onOpenModule = { nav.navigate(ModuleRoute(it)) },
                            onImport = { startImport(null, null) },
                            onAbout = { nav.navigate(AboutRoute) },
                        )
                    }
                    composable<ModuleRoute> { entry ->
                        val code = entry.toRoute<ModuleRoute>().code
                        ModuleScreen(
                            onBack = { nav.popBackStack() },
                            onSearch = ::openSearch,
                            onImport = { week -> startImport(code, week) },
                            onOpenDocument = { nav.navigate(DocumentRoute(it)) },
                            // Reopen under the new code, replacing this page in the back stack.
                            onRenamed = { newCode ->
                                nav.navigate(ModuleRoute(newCode)) { popUpTo<ModuleRoute> { inclusive = true } }
                            },
                        )
                    }
                    composable<AboutRoute> { AboutScreen(onBack = { nav.popBackStack() }) }
                    composable<DocumentRoute> {
                        DocumentScreen(
                            onBack = { nav.popBackStack() },
                            onOpenPage = { docId, page, startMs -> nav.navigate(ViewerRoute(docId, page ?: 0, startMs ?: -1)) },
                        )
                    }
                }
                composable<ViewerRoute> { ViewerScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }

    if (draft.rows.isNotEmpty()) {
        ImportSheet(
            draft = draft,
            existingModules = existingModules,
            callbacks = ImportCallbacks(
                onDefaultModule = importVm::setDefaultModule,
                onDefaultWeek = importVm::setDefaultWeek,
                onRowModule = importVm::setRowModule,
                onRowWeek = importVm::setRowWeek,
                onRowType = importVm::setRowType,
                onRemoveRow = importVm::removeRow,
                onImport = importVm::importReady,
                onCancel = importVm::cancel,
            ),
        )
    }
}

private fun NavHostController.switchTab(tab: Tab) = navigate(tab.graph) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Re-tapping the selected tab goes back to its first screen. */
private fun NavHostController.popToTabRoot(tab: Tab) {
    val root: Any = when (tab) {
        Tab.Search -> SearchRoute
        Tab.Ask -> AskRoute
        Tab.Library -> LibraryRoute
    }
    popBackStack(root, inclusive = false)
}
