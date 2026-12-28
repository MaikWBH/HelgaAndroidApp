package com.helga.android

import android.net.Uri
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.ui.ai.AiGenerateScreen
import com.helga.android.ui.ai.AiRemixScreen
import com.helga.android.ui.onboarding.OnboardingScreen
import com.helga.android.ui.receipts.CostOverviewScreen
import com.helga.android.ui.receipts.ProductPriceDetailScreen
import com.helga.android.ui.receipts.ProductPriceListScreen
import com.helga.android.ui.receipts.ReceiptDetailScreen
import com.helga.android.ui.receipts.ReceiptListScreen
import com.helga.android.ui.receipts.ReceiptLexiconScreen
import com.helga.android.ui.receipts.ReceiptScanScreen
import com.helga.android.ui.recipes.RecipeCookScreen
import com.helga.android.ui.recipes.RecipeDetailScreen
import com.helga.android.ui.recipes.RecipeFormScreen
import com.helga.android.ui.recipes.RecipeListScreen
import com.helga.android.ui.recipes.MarkdownImportScreen
import com.helga.android.ui.recipes.MarkdownSaveTarget
import com.helga.android.ui.recipes.PhotoImportScreen
import com.helga.android.ui.recipes.UrlImportScreen
import com.helga.android.ui.settings.SettingsScreen
import com.helga.android.ui.shopping.ShoppingListScreen
import com.helga.android.ui.stats.StatsScreen
import com.helga.android.ui.stores.StoreListScreen
import com.helga.android.ui.weekplan.WeekplanRecipePickerScreen
import com.helga.android.ui.weekplan.WeekplanScreen
import kotlinx.coroutines.flow.first
import java.net.URLEncoder

internal const val ROUTE_ONBOARDING = "onboarding"
internal const val ROUTE_RECIPES = "recipes"
internal const val ROUTE_SHOPPING = "shopping"
internal const val ROUTE_STORES = "stores"
internal const val ROUTE_RECEIPT_LEXICON = "receipts/lexicon"
internal const val ROUTE_WEEKPLAN = "weekplan"
internal const val ROUTE_RECEIPTS = "receipts"
internal const val ROUTE_RECEIPTS_COST_OVERVIEW = "receipts/cost-overview"
internal const val ROUTE_RECEIPTS_PRODUCTS = "receipts/products"
internal const val ROUTE_PRODUCT_PRICE_DETAIL = "receipts/products/{productKey}"
internal const val ROUTE_RECEIPT_SCAN = "receipts/scan?listId={listId}&reviewId={reviewId}"
internal const val ROUTE_RECEIPT_DETAIL = "receipts/detail/{receiptId}"
internal const val ROUTE_RECIPE_DETAIL = "recipe/{recipeId}"
internal const val ROUTE_RECIPE_CREATE = "recipe/new"
internal const val ROUTE_RECIPE_EDIT = "recipe/{recipeId}/edit"
internal const val ROUTE_RECIPE_COOK = "recipe/{recipeId}/cook"
internal const val ROUTE_RECIPE_REMIX = "recipe/{recipeId}/remix"
internal const val ROUTE_RECIPE_URL_IMPORT = "recipe/url-import"
internal const val ROUTE_RECIPE_PHOTO_IMPORT = "recipe/photo-import"
internal const val ROUTE_RECIPE_MD_IMPORT = "recipe/md-import"
internal const val ROUTE_AI_GENERATE = "ai/generate"
internal const val ROUTE_SETTINGS = "settings"
internal const val ROUTE_STATS = "stats"
internal const val ROUTE_WEEKPLAN_PICK_RECIPE = "weekplan/pick-recipe/{dayId}"

internal fun recipeDetailRoute(id: String) = "recipe/$id"
internal fun recipeUrlImportRoute(url: String) = "$ROUTE_RECIPE_URL_IMPORT?url=${Uri.encode(url)}"
internal fun recipeEditRoute(id: String) = "recipe/$id/edit"
internal fun recipeCookRoute(id: String) = "recipe/$id/cook"
internal fun recipeRemixRoute(id: String) = "recipe/$id/remix"
internal fun weekplanPickRecipeRoute(dayId: String) = "weekplan/pick-recipe/$dayId"
internal fun receiptScanRoute(listId: String? = null, reviewId: String? = null) =
    "receipts/scan?listId=${listId.orEmpty()}&reviewId=${reviewId.orEmpty()}"
internal fun receiptDetailRoute(receiptId: String) = "receipts/detail/$receiptId"
internal fun productPriceDetailRoute(key: String) =
    "receipts/products/${URLEncoder.encode(key, "UTF-8").replace("+", "%20")}"

private val ROOT_ROUTES = setOf(ROUTE_SHOPPING, ROUTE_RECIPES, ROUTE_WEEKPLAN, ROUTE_RECEIPTS)

private data class BottomNavItem(val route: String, val icon: ImageVector, val labelRes: Int)

private val bottomNavItems = listOf(
    BottomNavItem(ROUTE_SHOPPING, Icons.Filled.ShoppingCart, R.string.nav_shopping),
    BottomNavItem(ROUTE_RECIPES, Icons.Filled.Restaurant, R.string.nav_recipes),
    BottomNavItem(ROUTE_WEEKPLAN, Icons.Filled.CalendarMonth, R.string.nav_weekplan),
    BottomNavItem(ROUTE_RECEIPTS, Icons.AutoMirrored.Filled.ReceiptLong, R.string.nav_receipts),
)

/** Wurzel-Ziel ansteuern wie in der Bottom-Bar: Zustand der anderen Reiter bleibt erhalten. */
private fun NavHostController.navigateToRoot(route: String) {
    navigate(route) {
        popUpTo(ROUTE_SHOPPING) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun HelgaNavGraph(
    preferences: AppPreferences,
    launchRequest: LaunchRequest?,
    onLaunchHandled: () -> Unit,
    widthSizeClass: WindowWidthSizeClass = WindowWidthSizeClass.Compact,
) {
    val navController: NavHostController = rememberNavController()
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    val showBottomNav = currentRoute in ROOT_ROUTES

    // Das Startziel wird aus den gespeicherten Zugangsdaten abgeleitet, statt nachträglich vom
    // Onboarding wegzunavigieren – siehe [startRouteFor]. Einmal je Komposition gelesen, nach
    // einer Activity-Neuerstellung also frisch und korrekt. Der Effekt hat bewusst keine
    // Abhängigkeit zum Navigationszustand und navigiert nicht: genau das war der alte Fehler.
    var startRoute by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        startRoute = startRouteFor(preferences.connection.first().isConfigured, importUrl = null)
    }
    val route = startRoute
    if (route == null) {
        Surface(Modifier.fillMaxSize()) {}
        return
    }

    // Start-Wunsch ausführen (plattform A10). Vor der Einrichtung wartet er. Text, Eintippen und
    // Sprechen verbraucht erst die Einkaufsliste selbst.
    LaunchedEffect(launchRequest, currentRoute) {
        val request = launchRequest ?: return@LaunchedEffect
        if (currentRoute == null || currentRoute == ROUTE_ONBOARDING) return@LaunchedEffect
        when (request) {
            is LaunchRequest.ImportRecipe -> {
                onLaunchHandled()
                navController.navigate(recipeUrlImportRoute(request.url))
            }
            LaunchRequest.OpenShopping -> {
                onLaunchHandled()
                navController.navigateToRoot(ROUTE_SHOPPING)
            }
            LaunchRequest.OpenWeekplan -> {
                onLaunchHandled()
                navController.navigateToRoot(ROUTE_WEEKPLAN)
            }
            is LaunchRequest.OpenRecipe -> {
                onLaunchHandled()
                navController.navigate(recipeDetailRoute(request.recipeId))
            }
            is LaunchRequest.SharedText, LaunchRequest.AddItem, LaunchRequest.VoiceItem ->
                if (currentRoute != ROUTE_SHOPPING) navController.navigateToRoot(ROUTE_SHOPPING)
        }
    }

    val useRail = showBottomNav && widthSizeClass != WindowWidthSizeClass.Compact

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomNav && !useRail) {
                NavigationBar {
                    bottomNavItems.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = { navController.navigateToRoot(item.route) },
                            icon = {
                                Icon(imageVector = item.icon, contentDescription = stringResource(item.labelRes))
                            },
                            label = { Text(stringResource(item.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
        ) {
            if (useRail) {
                NavigationRail(modifier = Modifier.fillMaxHeight()) {
                    bottomNavItems.forEach { item ->
                        NavigationRailItem(
                            selected = currentRoute == item.route,
                            onClick = { navController.navigateToRoot(item.route) },
                            icon = {
                                Icon(imageVector = item.icon, contentDescription = stringResource(item.labelRes))
                            },
                            label = { Text(stringResource(item.labelRes)) },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                NavHost(
                    modifier = if (widthSizeClass == WindowWidthSizeClass.Expanded) Modifier.widthIn(max = 840.dp) else Modifier,
                    navController = navController,
                    startDestination = route,
                ) {
                    composable(ROUTE_ONBOARDING) {
                        OnboardingScreen(
                            onContinue = {
                                navController.navigate(ROUTE_SHOPPING) {
                                    popUpTo(ROUTE_ONBOARDING) { inclusive = true }
                                }
                            },
                        )
                    }
                    composable(ROUTE_SHOPPING) {
                        ShoppingListScreen(
                            onNavigateToWeekplan = { navController.navigate(ROUTE_WEEKPLAN) },
                            onNavigateToReceiptScan = { listId ->
                                navController.navigate(receiptScanRoute(listId))
                            },
                            onNavigateToReceipts = { navController.navigate(ROUTE_RECEIPTS) },
                            onNavigateToStores = { navController.navigate(ROUTE_STORES) },
                            onNavigateToSettings = { navController.navigate(ROUTE_SETTINGS) },
                            launchRequest = launchRequest?.takeIf {
                                it is LaunchRequest.SharedText || it == LaunchRequest.AddItem || it == LaunchRequest.VoiceItem
                            },
                            onLaunchHandled = onLaunchHandled,
                        )
                    }
                    composable(ROUTE_RECIPES) {
                        RecipeListScreen(
                            onRecipeClick = { id -> navController.navigate(recipeDetailRoute(id)) },
                            onCreateClick = { navController.navigate(ROUTE_RECIPE_CREATE) },
                            onImportClick = { navController.navigate(ROUTE_RECIPE_URL_IMPORT) },
                            onPhotoImportClick = { navController.navigate(ROUTE_RECIPE_PHOTO_IMPORT) },
                            onMarkdownImportClick = { navController.navigate(ROUTE_RECIPE_MD_IMPORT) },
                            onAiGenerateClick = { navController.navigate(ROUTE_AI_GENERATE) },
                            onSettingsClick = { navController.navigate(ROUTE_SETTINGS) },
                        )
                    }
                    composable(ROUTE_WEEKPLAN) {
                        WeekplanScreen(
                            onAddRecipeForDay = { dayId ->
                                navController.navigate(weekplanPickRecipeRoute(dayId))
                            },
                            onNavigateToRecipe = { id -> navController.navigate(recipeDetailRoute(id)) },
                            onNavigateToSettings = { navController.navigate(ROUTE_SETTINGS) },
                        )
                    }
                    composable(
                        route = ROUTE_WEEKPLAN_PICK_RECIPE,
                        arguments = listOf(navArgument("dayId") { type = NavType.StringType }),
                    ) {
                        WeekplanRecipePickerScreen(
                            onBack = { navController.popBackStack() },
                            onRecipePicked = { navController.popBackStack() },
                            onRecipeClick = { id -> navController.navigate(recipeDetailRoute(id)) },
                        )
                    }
                    composable(
                        route = "$ROUTE_RECIPE_URL_IMPORT?url={url}",
                        arguments = listOf(
                            navArgument("url") {
                                type = NavType.StringType
                                nullable = true
                                defaultValue = null
                            },
                        ),
                    ) { entry ->
                        UrlImportScreen(
                            onBack = { navController.popBackStack() },
                            initialUrl = entry.arguments?.getString("url"),
                        )
                    }
                    composable(ROUTE_RECIPE_PHOTO_IMPORT) {
                        PhotoImportScreen(
                            onBack = { navController.popBackStack() },
                            onSaved = { id ->
                                navController.navigate(recipeDetailRoute(id)) {
                                    popUpTo(ROUTE_RECIPES)
                                }
                            },
                        )
                    }
                    composable(ROUTE_RECIPE_MD_IMPORT) {
                        MarkdownImportScreen(
                            onBack = { navController.popBackStack() },
                            onSaved = { target ->
                                when (target) {
                                    is MarkdownSaveTarget.Detail ->
                                        navController.navigate(recipeDetailRoute(target.recipeId)) { popUpTo(ROUTE_RECIPES) }
                                    MarkdownSaveTarget.RecipeList ->
                                        navController.popBackStack(ROUTE_RECIPES, inclusive = false)
                                }
                            },
                        )
                    }
                    composable(ROUTE_AI_GENERATE) {
                        AiGenerateScreen(
                            onBack = { navController.popBackStack() },
                            onSaved = { id ->
                                navController.navigate(recipeDetailRoute(id)) {
                                    popUpTo(ROUTE_RECIPES)
                                }
                            },
                        )
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onLoggedOut = {
                                navController.navigate(ROUTE_ONBOARDING) {
                                    popUpTo(0) { inclusive = true }
                                }
                            },
                            onStoresClick = { navController.navigate(ROUTE_STORES) },
                            onReceiptLexiconClick = { navController.navigate(ROUTE_RECEIPT_LEXICON) },
                        )
                    }
                    composable(ROUTE_RECEIPT_LEXICON) {
                        ReceiptLexiconScreen(onBack = { navController.popBackStack() })
                    }
                    composable(ROUTE_STORES) {
                        StoreListScreen(onBack = { navController.popBackStack() })
                    }
                    composable(ROUTE_RECEIPTS) {
                        ReceiptListScreen(
                            onReceiptClick = { id -> navController.navigate(receiptDetailRoute(id)) },
                            onScanClick = { navController.navigate(receiptScanRoute(null)) },
                            onCostOverviewClick = { navController.navigate(ROUTE_RECEIPTS_COST_OVERVIEW) },
                            onProductsClick = { navController.navigate(ROUTE_RECEIPTS_PRODUCTS) },
                            onStatsClick = { navController.navigate(ROUTE_STATS) },
                        )
                    }
                    composable(ROUTE_STATS) {
                        StatsScreen(onBack = { navController.popBackStack() })
                    }
                    composable(
                        route = ROUTE_RECEIPT_DETAIL,
                        arguments = listOf(navArgument("receiptId") { type = NavType.StringType }),
                    ) {
                        ReceiptDetailScreen(
                            onBack = { navController.popBackStack() },
                            onProductClick = { key -> navController.navigate(productPriceDetailRoute(key)) },
                            onReview = { id -> navController.navigate(receiptScanRoute(reviewId = id)) },
                        )
                    }
                    composable(ROUTE_RECEIPTS_COST_OVERVIEW) {
                        CostOverviewScreen(
                            onBack = { navController.popBackStack() },
                            onProductClick = { key -> navController.navigate(productPriceDetailRoute(key)) },
                            onAllProductsClick = { navController.navigate(ROUTE_RECEIPTS_PRODUCTS) },
                        )
                    }
                    composable(ROUTE_RECEIPTS_PRODUCTS) {
                        ProductPriceListScreen(
                            onBack = { navController.popBackStack() },
                            onProductClick = { key -> navController.navigate(productPriceDetailRoute(key)) },
                        )
                    }
                    composable(
                        route = ROUTE_PRODUCT_PRICE_DETAIL,
                        arguments = listOf(navArgument("productKey") { type = NavType.StringType }),
                    ) {
                        ProductPriceDetailScreen(onBack = { navController.popBackStack() })
                    }
                    composable(
                        route = ROUTE_RECEIPT_SCAN,
                        arguments = listOf(
                            navArgument("listId") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                            navArgument("reviewId") {
                                type = NavType.StringType
                                defaultValue = ""
                            },
                        ),
                    ) { backStackEntry ->
                        val listId = backStackEntry.arguments?.getString("listId").orEmpty()
                        ReceiptScanScreen(
                            shoppingListId = listId.ifBlank { null },
                            onBack = { navController.popBackStack() },
                            onSaved = { navController.popBackStack() },
                            onOpenReceipt = { id ->
                                navController.navigate(receiptDetailRoute(id)) {
                                    popUpTo(ROUTE_RECEIPT_SCAN) { inclusive = true }
                                }
                            },
                        )
                    }
                    composable(
                        route = ROUTE_RECIPE_DETAIL,
                        arguments = listOf(navArgument("recipeId") { type = NavType.StringType }),
                    ) {
                        RecipeDetailScreen(
                            onBack = { navController.popBackStack() },
                            onEdit = { id -> navController.navigate(recipeEditRoute(id)) },
                            onCook = { id -> navController.navigate(recipeCookRoute(id)) },
                            onNewRecipe = { navController.navigate(ROUTE_RECIPE_CREATE) },
                            onAiGenerate = { navController.navigate(ROUTE_AI_GENERATE) },
                            onImport = { navController.navigate(ROUTE_RECIPE_URL_IMPORT) },
                            onPhotoImport = { navController.navigate(ROUTE_RECIPE_PHOTO_IMPORT) },
                            onMarkdownImport = { navController.navigate(ROUTE_RECIPE_MD_IMPORT) },
                            onRemix = { id -> navController.navigate(recipeRemixRoute(id)) },
                        )
                    }
                    composable(
                        route = ROUTE_RECIPE_COOK,
                        arguments = listOf(navArgument("recipeId") { type = NavType.StringType }),
                    ) {
                        RecipeCookScreen(onBack = { navController.popBackStack() })
                    }
                    composable(
                        route = ROUTE_RECIPE_REMIX,
                        arguments = listOf(navArgument("recipeId") { type = NavType.StringType }),
                    ) {
                        AiRemixScreen(
                            onBack = { navController.popBackStack() },
                            onSaved = { id ->
                                navController.navigate(recipeDetailRoute(id)) {
                                    popUpTo(ROUTE_RECIPES)
                                }
                            },
                        )
                    }
                    composable(ROUTE_RECIPE_CREATE) {
                        RecipeFormScreen(onBack = { navController.popBackStack() })
                    }
                    composable(
                        route = ROUTE_RECIPE_EDIT,
                        arguments = listOf(navArgument("recipeId") { type = NavType.StringType }),
                    ) {
                        RecipeFormScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }
}
