package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kua.miguel.mobdeve.s11.argamosakuamp.Graph
import com.kua.miguel.mobdeve.s11.argamosakuamp.Session

/** The whole app. Everything below here gets [graph], so tests can show it with their own, and use [onReady] to open any screen. */
@Composable
fun OffLine(graph: Graph, onReady: (NavHostController) -> Unit = {}) {
    val settings by graph.settings.settings.collectAsStateWithLifecycle(null)
    val session by graph.session.collectAsStateWithLifecycle()
    val s = settings ?: return
    OffTheme(s) {
        CompositionLocalProvider(LocalGraph provides graph) {
            Box(Modifier.fillMaxSize().background(LocalPalette.current.bg)) {
                when (val open = session) {
                    Session.Loading -> Unit
                    Session.SignedOut -> AuthScreen(viewModel(key = "auth") { AuthVm(graph) }, guest = false)
                    // Another account means new screens, so nothing of the last person stays behind.
                    is Session.Open -> key(open.store.owner) { Main(graph, open, onReady) }
                }
            }
        }
    }
}

@Composable
private fun Main(graph: Graph, open: Session.Open, onReady: (NavHostController) -> Unit) {
    val nav = rememberNavController()
    LaunchedEffect(nav) { onReady(nav) }
    val store = open.store
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    val back: () -> Unit = { if (!nav.popBackStack()) nav.navigate(Tab.LIST.route) }
    val tab: (Tab) -> Unit = { t ->
        nav.navigate(t.route) {
            popUpTo(nav.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val toList: () -> Unit = { if (!nav.popBackStack(Tab.LIST.route, false)) nav.navigate(Tab.LIST.route) { popUpTo(0) } }
    fun NavBackStackEntry.text(key: String) = arguments?.getString(key)
    fun optional(name: String) = navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }
    NavHost(nav, Tab.LIST.route) {
        composable(Tab.LIST.route) { ListScreen(viewModel { ListVm(graph, store) }, go, tab) }
        composable(Tab.KITCHEN.route) { KitchenScreen(viewModel { KitchenVm(graph, store) }, go, tab) }
        composable(Tab.PAST.route) { PastScreen(viewModel { PastVm(graph, store) }, go, tab) }
        composable(Tab.PROFILE.route) { ProfileScreen(viewModel(key = "p" + open.user?.email) { ProfileVm(graph, store, open.user) }, go, tab) }
        composable("lists?new={new}&edit={edit}", listOf(optional("new"), optional("edit"))) {
            ListsScreen(viewModel { ListsVm(graph, store) }, it.text("new") == "true", it.text("edit"), back, toList)
        }
        composable("item/{id}") { e -> ItemScreen(viewModel { ItemVm(graph, store, e.text("id")!!) }, back, go) }
        composable("shop/{id}") { e ->
            ShopScreen(viewModel { ShopVm(graph, store, e.text("id")!!) }, back) { trip -> nav.navigate("finished/$trip") { popUpTo(Tab.LIST.route) } }
        }
        composable("finished/{id}") { e ->
            FinishedScreen(viewModel { TripVm(graph, store, e.text("id")!!) }, toList) { list ->
                if (list == null) toList() else nav.navigate("shop/$list") { popUpTo(Tab.LIST.route) }
            }
        }
        composable("trip/{id}") { e -> TripScreen(viewModel { TripVm(graph, store, e.text("id")!!) }, back, toList) }
        composable("spending") { SpendingScreen(viewModel { MoneyVm(graph, store) }, back) }
        composable("prices") { PricesScreen(viewModel { MoneyVm(graph, store) }, back, go) }
        composable("price/{name}") { e -> PriceScreen(viewModel { MoneyVm(graph, store) }, e.text("name").orEmpty(), back) }
        composable("recipe/{id}") { e -> RecipeScreen(viewModel { RecipeVm(graph, store, e.text("id")) }, back, go) }
        composable("recipe-edit/{id}") { e ->
            val id = e.text("id").takeIf { it != "new" }
            RecipeEditScreen(viewModel { RecipeVm(graph, store, id) }, back) { saved -> if (id != null) back() else nav.navigate("recipe/$saved") { popUpTo(Tab.KITCHEN.route) } }
        }
        composable("settings") { SettingsScreen(viewModel { SettingsVm(graph, store, open.user) }, back, go) }
        composable("settings/{page}") { e -> SettingsPage(viewModel(key = "s" + open.user?.email) { SettingsVm(graph, store, open.user) }, e.text("page").orEmpty(), back, go) }
        composable("login?signup={signup}", listOf(optional("signup"))) { AuthScreen(viewModel { AuthVm(graph) }, guest = true, startSignUp = it.text("signup") == "true", back) }
    }
}
