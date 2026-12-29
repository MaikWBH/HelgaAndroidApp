package com.helga.android.ui.shopping

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.helga.android.LaunchRequest
import com.helga.android.R
import com.helga.android.data.local.entity.QuickEmojiEntity
import com.helga.android.data.model.ItemOrigin
import com.helga.android.data.model.ItemOrigins
import com.helga.android.data.local.entity.ShoppingItemEntity
import com.helga.android.data.local.entity.ShoppingListStapleEntity
import com.helga.android.data.local.entity.StoreAisleEntity
import com.helga.android.data.local.entity.StoreEntity
import com.helga.android.data.local.entity.OffProductEntity
import com.helga.android.data.repository.sortAisleNames
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListScreen(
    onNavigateToWeekplan: () -> Unit = {},
    onNavigateToReceiptScan: (String?) -> Unit = {},
    onNavigateToReceipts: () -> Unit = {},
    onNavigateToStores: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    // Start-Wunsch aus Teilen, App-Kürzel oder Widget (plattform A10); nur Text, Eintippen, Sprechen.
    launchRequest: LaunchRequest? = null,
    onLaunchHandled: () -> Unit = {},
    viewModel: ShoppingListViewModel = hiltViewModel(),
) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val activeListId by viewModel.activeListId.collectAsStateWithLifecycle()
    val itemsByAisle by viewModel.itemsByAisle.collectAsStateWithLifecycle()
    val quickEmojis by viewModel.quickEmojis.collectAsStateWithLifecycle()
    val storeAisles by viewModel.storeAisles.collectAsStateWithLifecycle()
    val aisleSortMap by viewModel.aisleSortMap.collectAsStateWithLifecycle()
    val staples by viewModel.staples.collectAsStateWithLifecycle()
    val checkMode by viewModel.checkMode.collectAsStateWithLifecycle()
    val activeStore by viewModel.activeStore.collectAsStateWithLifecycle()
    val allStores by viewModel.allStores.collectAsStateWithLifecycle()
    val weekplanHasRecipes by viewModel.weekplanHasRecipes.collectAsStateWithLifecycle()
    val currentListEmpty by viewModel.currentListEmpty.collectAsStateWithLifecycle()
    val showScanReminder by viewModel.showScanReminder.collectAsStateWithLifecycle()
    val costEstimate by viewModel.costEstimate.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val scannedProduct by viewModel.scannedProduct.collectAsStateWithLifecycle()
    val userAllergies by viewModel.userAllergies.collectAsStateWithLifecycle()
    val catalogProducts by viewModel.catalogProducts.collectAsStateWithLifecycle()
    val shareDraft by viewModel.shareDraft.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val addFieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val voiceLauncher = rememberVoiceLauncher(onText = viewModel::addSpokenItems)
    // „Eintippen“ aus Kürzel oder Widget wartet hier, bis das Feld bedienbar ist (siehe unten).
    var addFieldFocusRequested by remember { mutableStateOf(false) }

    LaunchedEffect(launchRequest) {
        when (launchRequest) {
            is LaunchRequest.SharedText -> {
                viewModel.startShare(launchRequest.text)
                onLaunchHandled()
            }
            LaunchRequest.AddItem -> {
                addFieldFocusRequested = true
                onLaunchHandled()
            }
            // Ohne Spracherkennung auf dem Gerät wird aus „Sprechen“ ein „Eintippen“.
            LaunchRequest.VoiceItem -> {
                if (voiceLauncher != null) voiceLauncher() else addFieldFocusRequested = true
                onLaunchHandled()
            }
            else -> Unit
        }
    }

    // Beim Kaltstart ist das Feld gesperrt, bis die aktive Liste geladen ist, und es liegt im
    // Scaffold-Inhalt, der erst beim Messen entsteht — daher auf die Liste und einen Frame warten.
    LaunchedEffect(addFieldFocusRequested, activeListId) {
        if (!addFieldFocusRequested || activeListId == null) return@LaunchedEffect
        withFrameNanos { }
        if (runCatching { addFieldFocus.requestFocus() }.isSuccess) keyboard?.show()
        addFieldFocusRequested = false
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            when (message) {
                is ShoppingMessage.ItemsAdded -> {
                    // Neue Meldung ersetzt die alte, statt sich hinten anzustellen.
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val canUndo = message.undoIds.isNotEmpty()
                    launch {
                        val result = snackbarHostState.showSnackbar(
                            message = context.resources.getQuantityString(R.plurals.items_added, message.count, message.count),
                            actionLabel = if (canUndo) context.getString(R.string.shopping_undo) else null,
                            // Mit „Rückgängig“ länger stehen lassen: Zeit, das Erkannte in der Liste zu prüfen.
                            duration = if (canUndo) SnackbarDuration.Long else SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoAdded(message.undoIds)
                    }
                }
                is ShoppingMessage.ItemsDeleted -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch {
                        val result = snackbarHostState.showSnackbar(
                            message = message.name?.let { context.getString(R.string.shopping_item_deleted, it) }
                                ?: context.resources.getQuantityString(R.plurals.items_deleted, message.count, message.count),
                            actionLabel = context.getString(R.string.shopping_undo),
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(message.ids)
                    }
                }
                is ShoppingMessage.AisleRemembered -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch {
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.shopping_aisle_remembered, message.name, message.aisle),
                        )
                    }
                }
            }
        }
    }

    shareDraft?.let { draft ->
        ShareItemsSheet(
            draft = draft,
            lists = lists,
            onToggle = viewModel::toggleShareEntry,
            onTarget = viewModel::setShareTarget,
            onConfirm = viewModel::confirmShare,
            onDismiss = viewModel::dismissShare,
        )
    }

    val activeList = lists.find { it.id == activeListId }
    var showListDropdown by rememberSaveable { mutableStateOf(false) }
    var showOverflow by rememberSaveable { mutableStateOf(false) }
    var showNewListDialog by rememberSaveable { mutableStateOf(false) }
    var aislePickerItem by remember { mutableStateOf<ShoppingItemEntity?>(null) }
    var showStaplesSheet by rememberSaveable { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<ShoppingItemEntity?>(null) }
    var showStoreDropdown by rememberSaveable { mutableStateOf(false) }
    var showBarcodeScanner by rememberSaveable { mutableStateOf(false) }
    var showMyProductsSheet by rememberSaveable { mutableStateOf(false) }

    if (showNewListDialog) {
        NewListDialog(
            onDismiss = { showNewListDialog = false },
            onCreate = { name ->
                viewModel.createList(name)
                showNewListDialog = false
            },
        )
    }

    aislePickerItem?.let { item ->
        AislePickerDialog(
            aisles = storeAisles,
            onDismiss = { aislePickerItem = null },
            onPick = { aisleName ->
                viewModel.assignAisle(item, aisleName)
                aislePickerItem = null
            },
        )
    }

    if (showStaplesSheet) {
        StaplesSheet(
            staples = staples,
            onDismiss = { showStaplesSheet = false },
            onAddAll = {
                viewModel.addStaplesToList()
                showStaplesSheet = false
            },
            onAddStaple = viewModel::addStaple,
            onDeleteStaple = viewModel::deleteStaple,
            onSuggest = viewModel::suggestItems,
        )
    }

    if (showBarcodeScanner) {
        com.helga.android.ui.components.BarcodeScanner(
            onBarcodeDetected = { barcode ->
                viewModel.addItemFromBarcode(barcode)
                showBarcodeScanner = false
            },
            onDismiss = { showBarcodeScanner = false },
            modifier = Modifier.fillMaxSize(),
        )
    }

    if (showMyProductsSheet) {
        MyProductsSheet(
            products = catalogProducts,
            onDismiss = { showMyProductsSheet = false },
            onAddToList = { viewModel.addCatalogProductToList(it) },
            onRemove = { viewModel.removeCatalogProduct(it) },
            onScan = {
                showMyProductsSheet = false
                showBarcodeScanner = true
            },
        )
    }

    // Product Detail Dialog nach dem Scannen
    scannedProduct?.let { product ->
        ScannedProductDialog(
            product = product,
            activeStore = activeStore,
            userAllergies = userAllergies,
            onAddToList = { viewModel.confirmScannedProduct() },
            onSaveToCatalog = { viewModel.saveScannedToCatalog() },
            onDismiss = { viewModel.clearScannedProduct() },
        )
    }

    editItem?.let { item ->
        EditItemDialog(
            item = item,
            aisles = storeAisles,
            onDismiss = { editItem = null },
            onSave = { quantity, unit, name, newAisle ->
                viewModel.updateItem(item.id, quantity, unit, name, newAisle)
                editItem = null
            },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = { showListDropdown = true },
                        ),
                    ) {
                        Text(activeList?.name ?: stringResource(R.string.shopping_title))
                        Icon(imageVector = Icons.Filled.ExpandMore, contentDescription = null)
                        DropdownMenu(
                            expanded = showListDropdown,
                            onDismissRequest = { showListDropdown = false },
                        ) {
                            lists.forEach { list ->
                                DropdownMenuItem(
                                    text = { Text(list.name) },
                                    onClick = {
                                        viewModel.selectList(list.id)
                                        showListDropdown = false
                                    },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.shopping_new_list)) },
                                leadingIcon = { Icon(Icons.Filled.Add, null) },
                                onClick = {
                                    showListDropdown = false
                                    showNewListDialog = true
                                },
                            )
                        }
                    }
                },
                actions = {
                    val hasChecked = itemsByAisle.values.any { items -> items.any { it.isChecked == 1 } }
                    if (checkMode == "move" && hasChecked) {
                        IconButton(onClick = { viewModel.deleteCheckedItems() }) {
                            Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.shopping_finish))
                        }
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
                        }
                        DropdownMenu(
                            expanded = showOverflow,
                            onDismissRequest = { showOverflow = false },
                        ) {
                            if (checkMode == "keep") {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.shopping_delete_checked)) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                    onClick = {
                                        showOverflow = false
                                        viewModel.deleteCheckedItems()
                                    },
                                    enabled = hasChecked,
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.my_products_title)) },
                                leadingIcon = { Icon(Icons.Filled.Inventory2, null) },
                                onClick = {
                                    showOverflow = false
                                    showMyProductsSheet = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.shopping_menu_receipt)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, null) },
                                onClick = {
                                    showOverflow = false
                                    onNavigateToReceipts()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.stores_title)) },
                                leadingIcon = { Icon(Icons.Filled.Store, null) },
                                onClick = {
                                    showOverflow = false
                                    onNavigateToStores()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_title)) },
                                leadingIcon = { Icon(Icons.Filled.Settings, null) },
                                onClick = {
                                    showOverflow = false
                                    onNavigateToSettings()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.shopping_staples)) },
                                onClick = {
                                    showOverflow = false
                                    showStaplesSheet = true
                                },
                            )
                            if (staples.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.shopping_staples_add_all)) },
                                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                                    onClick = {
                                        showOverflow = false
                                        viewModel.addStaplesToList()
                                    },
                                    enabled = activeListId != null,
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { scaffoldPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding),
        ) {
            // Schnellstart-Banner
            if (weekplanHasRecipes && currentListEmpty && lists.isNotEmpty()) {
                Card(
                    onClick = {
                        val listId = activeListId ?: return@Card
                        viewModel.exportWeekToShoppingList(listId)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("📋", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.widthIn(min = 8.dp))
                        Text(
                            text = stringResource(R.string.shopping_weekplan_export_banner),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else if (!weekplanHasRecipes && currentListEmpty) {
                Card(
                    onClick = onNavigateToWeekplan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("📅", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.widthIn(min = 8.dp))
                        Text(
                            text = stringResource(R.string.shopping_weekplan_create_banner),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            // Kassenzettel-Scan-Erinnerung (Phase 3)
            if (showScanReminder) {
                Card(
                    onClick = { onNavigateToReceiptScan(activeListId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("🧾", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.widthIn(min = 8.dp))
                        Text(
                            text = stringResource(R.string.shopping_scan_reminder_banner),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { viewModel.dismissScanReminder() }) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_dismiss),
                            )
                        }
                    }
                }
            }
            if (allStores.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Store,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.widthIn(min = 6.dp))
                    Box {
                        Row(
                            modifier = Modifier.clickable(role = Role.Button) { showStoreDropdown = true },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = activeStore?.name
                                    ?: stringResource(R.string.shopping_no_store),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (activeStore != null)
                                    MaterialTheme.colorScheme.onSurface
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = showStoreDropdown,
                            onDismissRequest = { showStoreDropdown = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.shopping_no_store)) },
                                onClick = {
                                    viewModel.selectStore(null)
                                    showStoreDropdown = false
                                },
                                leadingIcon = if (activeStore == null) {
                                    { Icon(Icons.Filled.Check, contentDescription = null) }
                                } else null,
                            )
                            HorizontalDivider()
                            allStores.forEach { store ->
                                DropdownMenuItem(
                                    text = { Text(store.name) },
                                    onClick = {
                                        viewModel.selectStore(store.id)
                                        showStoreDropdown = false
                                    },
                                    leadingIcon = if (store.id == activeStore?.id) {
                                        { Icon(Icons.Filled.Check, contentDescription = null) }
                                    } else null,
                                )
                            }
                        }
                    }
                }
            }
            // Cost estimate card
            val estimate = costEstimate
            if (estimate != null && estimate.totalCost > 0) {
                CostEstimateCard(estimate = estimate)
            }
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.refresh() },
                modifier = Modifier.weight(1f),
            ) {
                when {
                    lists.isEmpty() -> EmptyListsState(
                        modifier = Modifier.fillMaxSize(),
                        onCreateList = { showNewListDialog = true },
                    )
                    itemsByAisle.isEmpty() -> EmptyItemsState(modifier = Modifier.fillMaxSize())
                    else -> {
                        val allItems = remember(itemsByAisle) { itemsByAisle.values.flatten() }
                        val sortedAisles = remember(itemsByAisle, aisleSortMap) {
                            sortAisleNames(itemsByAisle.keys, aisleSortMap)
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 8.dp),
                        ) {

                            if (checkMode == "move") {
                                // Offene Items nach Gang
                                sortedAisles.forEach { aisle ->
                                    val unchecked = (itemsByAisle[aisle] ?: emptyList()).filter { it.isChecked == 0 }
                                    if (unchecked.isEmpty()) return@forEach
                                    item(key = "header_$aisle") {
                                        AisleHeader(
                                            aisle = aisle.ifBlank { stringResource(R.string.shopping_no_aisle) },
                                        )
                                    }
                                    items(unchecked, key = { it.id }) { item ->
                                        SwipeableShoppingItem(
                                            item = item,
                                            showAisleButton = item.aisle.isBlank(),
                                            onToggle = { viewModel.toggleChecked(item) },
                                            onDelete = { viewModel.deleteItem(item) },
                                            onAssignAisle = { aislePickerItem = item },
                                            onEdit = { editItem = item },
                                        )
                                    }
                                }
                                // Abgehakt-Sektion
                                val checkedItems = allItems.filter { it.isChecked == 1 }
                                if (checkedItems.isNotEmpty()) {
                                    item(key = "checked_header") {
                                        Column {
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                            Text(
                                                text = stringResource(R.string.shopping_checked_section),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    items(checkedItems, key = { "checked_${it.id}" }) { item ->
                                        SwipeableShoppingItem(
                                            item = item,
                                            showAisleButton = false,
                                            onToggle = { viewModel.toggleChecked(item) },
                                            onDelete = { viewModel.deleteItem(item) },
                                            onAssignAisle = { aislePickerItem = item },
                                            onEdit = { editItem = item },
                                        )
                                    }
                                }
                            } else {
                                // Standard KEEP-Modus
                                sortedAisles.forEach { aisle ->
                                    val items = itemsByAisle[aisle] ?: return@forEach
                                    item(key = "header_$aisle") {
                                        AisleHeader(
                                            aisle = aisle.ifBlank { stringResource(R.string.shopping_no_aisle) },
                                        )
                                    }
                                    items(items, key = { it.id }) { item ->
                                        SwipeableShoppingItem(
                                            item = item,
                                            showAisleButton = item.aisle.isBlank(),
                                            onToggle = { viewModel.toggleChecked(item) },
                                            onDelete = { viewModel.deleteItem(item) },
                                            onAssignAisle = { aislePickerItem = item },
                                            onEdit = { editItem = item },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            QuickAddBar(
                activeListId = activeListId,
                quickEmojis = quickEmojis,
                onAdd = viewModel::addItem,
                onSuggest = viewModel::suggestItems,
                onEmojiClick = viewModel::addEmojiItem,
                onScanClick = { showBarcodeScanner = true },
                focusRequester = addFieldFocus,
                onVoiceClick = voiceLauncher,
            )
        }
    }
}

@Composable
private fun SwipeableShoppingItem(
    item: ShoppingItemEntity,
    showAisleButton: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onAssignAisle: () -> Unit,
    onEdit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val offsetX = remember { Animatable(0f) }
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    // Bewusst nicht „saveable": Die Lazy-Liste merkt sich solchen Zustand je Artikel, ein per „Rückgängig"
    // wiederhergestellter Artikel käme sonst als gelöscht zurück und würde sofort erneut gelöscht.
    var dismissed by remember { mutableStateOf(false) }

    // Aktion löst erst ab 35 % der Zeilenbreite aus – versehentliches Antippen wird so vermieden
    val threshold = rowWidthPx * 0.35f

    LaunchedEffect(dismissed) {
        if (dismissed) {
            delay(250)
            onDelete()
        }
    }

    AnimatedVisibility(
        visible = !dismissed,
        exit = shrinkVertically(tween(300)) + fadeOut(tween(300)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { rowWidthPx = it.width.toFloat() },
        ) {
            // Hintergrund nur sichtbar, sobald gewischt wird
            if (offsetX.value != 0f) {
                val isCheckSwipe = offsetX.value > 0
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            if (isCheckSwipe) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.error
                        )
                        .padding(horizontal = 20.dp),
                    contentAlignment = if (isCheckSwipe) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Icon(
                        imageVector = if (isCheckSwipe) Icons.Filled.Check else Icons.Filled.Delete,
                        contentDescription = null,
                        tint = if (isCheckSwipe) MaterialTheme.colorScheme.onPrimaryContainer
                               else MaterialTheme.colorScheme.onError,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .pointerInput(item.id) {
                        // Wischen erst NACH langem Drücken – normales Scrollen löst nichts aus
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                scope.launch { offsetX.snapTo(offsetX.value + dragAmount.x) }
                            },
                            onDragEnd = {
                                when {
                                    threshold > 0f && offsetX.value <= -threshold -> {
                                        // nach links → löschen
                                        scope.launch {
                                            offsetX.animateTo(-rowWidthPx, tween(200))
                                            dismissed = true
                                        }
                                    }
                                    threshold > 0f && offsetX.value >= threshold -> {
                                        // nach rechts → abhaken
                                        onToggle()
                                        scope.launch { offsetX.animateTo(0f, tween(200)) }
                                    }
                                    else -> scope.launch { offsetX.animateTo(0f, tween(200)) }
                                }
                            },
                            onDragCancel = {
                                scope.launch { offsetX.animateTo(0f, tween(200)) }
                            },
                        )
                    },
            ) {
                ShoppingItemRow(
                    item = item,
                    showAisleButton = showAisleButton,
                    onToggle = onToggle,
                    onAssignAisle = onAssignAisle,
                    onEdit = onEdit,
                )
            }
        }
    }
}

@Composable
private fun ShoppingItemRow(
    item: ShoppingItemEntity,
    showAisleButton: Boolean,
    onToggle: () -> Unit,
    onAssignAisle: () -> Unit,
    onEdit: () -> Unit,
) {
    val origins = remember(item.id, item.origins) { ItemOrigins.decode(item.origins) }
    val breakdown = remember(origins) { ItemOrigins.aggregateByRecipe(origins) }
    val recipes = remember(breakdown) { breakdown.map { it.recipe }.filter { it.isNotBlank() }.distinct() }
    val canExpand = breakdown.size >= 2
    var expanded by remember(item.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Checkbox(
                checked = item.isChecked == 1,
                onCheckedChange = { onToggle() },
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClick = onEdit)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (item.isChecked == 1) TextDecoration.LineThrough else null,
                        color = if (item.isChecked == 1)
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        else
                            MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    SourceBadge(item = item, recipes = recipes)
                }
                if (item.quantity != 1.0 || item.unit.isNotBlank()) {
                    Text(
                        text = if (item.unit.isBlank()) formatQty(item.quantity)
                               else "${formatQty(item.quantity)} ${item.unit}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (canExpand) {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = stringResource(R.string.shopping_recipe_breakdown),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (showAisleButton) {
                IconButton(onClick = onAssignAisle) {
                    Icon(
                        imageVector = Icons.Filled.LocalOffer,
                        contentDescription = stringResource(R.string.shopping_assign_aisle),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        AnimatedVisibility(visible = expanded && canExpand) {
            OriginBreakdown(
                breakdown = breakdown,
                modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
            )
        }
    }
}

/** Herkunfts-Badge: Rezeptname, "N Rezepte" oder Quelle (Manuell/Vorrat/…). */
@Composable
private fun SourceBadge(item: ShoppingItemEntity, recipes: List<String>) {
    val label = when {
        recipes.size >= 2 -> stringResource(R.string.shopping_source_recipes, recipes.size)
        recipes.size == 1 -> recipes.first()
        item.source == "staple" -> stringResource(R.string.pantry_title)
        item.source == "weekplan" -> stringResource(R.string.weekplan_title)
        item.source == "recipe" -> stringResource(R.string.shopping_source_recipe)
        else -> stringResource(R.string.shopping_source_manual)
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .widthIn(max = 140.dp)
            .background(
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.shapes.extraSmall,
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Aufgeklappte Aufschlüsselung: pro Rezept (bzw. "Manuell") die benötigte Menge. */
@Composable
private fun OriginBreakdown(breakdown: List<ItemOrigin>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        breakdown.forEach { origin ->
            val label = origin.recipe.ifBlank { stringResource(R.string.shopping_source_manual) }
            val qtyText = if (origin.unit.isBlank()) formatQty(origin.quantity)
                          else "${formatQty(origin.quantity)} ${origin.unit}"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "• $label",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = qtyText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatQty(q: Double): String =
    if (q % 1.0 == 0.0) q.toInt().toString() else q.toString()

@Composable
private fun EditItemDialog(
    item: ShoppingItemEntity,
    aisles: List<StoreAisleEntity>,
    onDismiss: () -> Unit,
    onSave: (quantity: Double, unit: String, name: String, aisle: String) -> Unit,
) {
    var quantityText by rememberSaveable(item.id) { mutableStateOf(item.quantity.toString()) }
    var unit by rememberSaveable(item.id) { mutableStateOf(item.unit) }
    var name by rememberSaveable(item.id) { mutableStateOf(item.name) }
    var aisle by rememberSaveable(item.id) { mutableStateOf(item.aisle) }
    var showAislePicker by rememberSaveable { mutableStateOf(false) }

    if (showAislePicker) {
        AislePickerDialog(
            aisles = aisles,
            onDismiss = { showAislePicker = false },
            onPick = { picked ->
                aisle = picked
                showAislePicker = false
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shopping_edit_item_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.recipe_form_food)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it },
                    label = { Text(stringResource(R.string.recipe_form_quantity)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text(stringResource(R.string.recipe_form_unit)) },
                    singleLine = true,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = { showAislePicker = true }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.shopping_item_aisle),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = aisle.ifBlank { stringResource(R.string.shopping_no_aisle) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { showAislePicker = true }) {
                        Icon(
                            imageVector = Icons.Filled.LocalOffer,
                            contentDescription = stringResource(R.string.shopping_assign_aisle),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val quantity = quantityText.replace(',', '.').toDoubleOrNull() ?: item.quantity
                    onSave(quantity, unit.trim(), name.trim(), aisle)
                },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.recipe_form_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.recipe_delete_confirm_cancel))
            }
        },
    )
}

@Composable
private fun AisleHeader(aisle: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = aisle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
    }
}

/** Gang wählen oder über das Textfeld einen eigenen anlegen; [onPick] bekommt auch neue Namen. */
@Composable
private fun AislePickerDialog(
    aisles: List<StoreAisleEntity>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var newName by rememberSaveable { mutableStateOf("") }
    val create = { if (newName.isNotBlank()) onPick(newName.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shopping_assign_aisle)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.shopping_aisle_picker_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.shopping_aisle_new)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { create() }),
                    trailingIcon = {
                        IconButton(onClick = create, enabled = newName.isNotBlank()) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = stringResource(R.string.shopping_aisle_create),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                // Begrenzt, damit Textfeld und Knöpfe auch bei vielen Gängen sichtbar bleiben
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    items(aisles, key = { it.id }) { aisle ->
                        TextButton(
                            onClick = { onPick(aisle.aisleName) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(aisle.aisleName)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.recipe_delete_confirm_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StaplesSheet(
    staples: List<ShoppingListStapleEntity>,
    onDismiss: () -> Unit,
    onAddAll: () -> Unit,
    onAddStaple: (String) -> Unit,
    onDeleteStaple: (ShoppingListStapleEntity) -> Unit,
    onSuggest: suspend (String) -> List<String>,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    var newName by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(newName) {
        if (newName.length >= 2) {
            delay(300)
            suggestions = onSuggest(newName)
        } else {
            suggestions = emptyList()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shopping_staples),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (staples.isNotEmpty()) {
                    TextButton(onClick = onAddAll) {
                        Text(stringResource(R.string.shopping_staples_add_all))
                    }
                }
            }
            HorizontalDivider()
            if (suggestions.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(suggestions, key = { it }) { suggestion ->
                        SuggestionChip(
                            onClick = {
                                onAddStaple(suggestion)
                                newName = ""
                                suggestions = emptyList()
                            },
                            label = { Text(suggestion) },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.shopping_staple_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (newName.isNotBlank()) {
                            onAddStaple(newName)
                            newName = ""
                        }
                    }),
                )
                IconButton(onClick = {
                    if (newName.isNotBlank()) {
                        onAddStaple(newName)
                        newName = ""
                    }
                }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.shopping_staple_add))
                }
            }
            if (staples.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.shopping_staples_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(staples, key = { it.id }) { staple ->
                        ListItem(
                            headlineContent = { Text(staple.name) },
                            trailingContent = {
                                IconButton(onClick = { onDeleteStaple(staple) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = stringResource(R.string.recipe_delete),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmojiQuickButton(emoji: QuickEmojiEntity, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.widthIn(min = 48.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Text(text = emoji.emoji, fontSize = 24.sp)
        }
    }
}

@Composable
private fun QuickAddBar(
    activeListId: String?,
    quickEmojis: List<QuickEmojiEntity>,
    onAdd: (String) -> Unit,
    onSuggest: suspend (String) -> List<String>,
    onEmojiClick: (QuickEmojiEntity) -> Unit,
    onScanClick: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    // null = keine Spracherkennung auf dem Gerät; dann bleibt das Mikrofon weg.
    onVoiceClick: (() -> Unit)? = null,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(text) {
        if (text.length >= 2) {
            delay(300)
            suggestions = onSuggest(text)
        } else {
            suggestions = emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        if (quickEmojis.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(quickEmojis, key = { it.id }) { emoji ->
                    EmojiQuickButton(emoji = emoji, onClick = { onEmojiClick(emoji) })
                }
            }
        }
        if (suggestions.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(suggestions, key = { it }) { suggestion ->
                    SuggestionChip(
                        onClick = {
                            text = ""
                            suggestions = emptyList()
                            onAdd(suggestion)
                        },
                        label = { Text(suggestion) },
                    )
                }
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .focusRequester(focusRequester),
            placeholder = { Text(stringResource(R.string.shopping_add_hint)) },
            singleLine = true,
            enabled = activeListId != null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(
                onDone = {
                    if (text.isNotBlank()) {
                        val name = text
                        text = ""
                        suggestions = emptyList()
                        onAdd(name)
                    }
                }
            ),
            leadingIcon = {
                IconButton(onClick = onScanClick, enabled = activeListId != null) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = stringResource(R.string.shopping_scanner_button),
                        tint = if (activeListId != null) MaterialTheme.colorScheme.primary
                               else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            trailingIcon = {
                if (text.isNotBlank()) {
                    IconButton(onClick = {
                        val name = text
                        text = ""
                        suggestions = emptyList()
                        onAdd(name)
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.shopping_add_item))
                    }
                } else if (onVoiceClick != null) {
                    IconButton(onClick = onVoiceClick, enabled = activeListId != null) {
                        Icon(Icons.Filled.Mic, contentDescription = stringResource(R.string.voice_add_item))
                    }
                }
            },
        )
    }
}

@Composable
private fun EmptyListsState(modifier: Modifier = Modifier, onCreateList: () -> Unit) {
    // LazyColumn statt Box, damit Pull-to-Refresh die Scroll-Geste auch ohne Inhalt erkennt.
    LazyColumn(modifier = modifier) {
        item {
            Box(
                modifier = Modifier.fillParentMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.shopping_no_lists),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    TextButton(onClick = onCreateList) {
                        Text(stringResource(R.string.shopping_new_list))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyItemsState(modifier: Modifier = Modifier) {
    // LazyColumn statt Box, damit Pull-to-Refresh die Scroll-Geste auch ohne Inhalt erkennt.
    LazyColumn(modifier = modifier) {
        item {
            Box(
                modifier = Modifier.fillParentMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.shopping_empty),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NewListDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shopping_new_list)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.shopping_list_name)) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onCreate(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.shopping_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.recipe_delete_confirm_cancel))
            }
        },
    )
}

@Composable
private fun CostEstimateCard(estimate: com.helga.android.data.model.ListCostEstimate) {
    var showDetails by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(if (showDetails) R.string.common_collapse else R.string.common_expand),
            ) { showDetails = !showDetails },
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("💶", style = MaterialTheme.typography.titleMedium)
                    Column {
                        Text(
                            text = String.format("%.2f €", estimate.totalCost),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.shopping_estimate_accuracy, (estimate.estimatedAccuracy * 100).toInt()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (estimate.storeComparison.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (showDetails) MaterialTheme.colorScheme.primary
                               else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (showDetails && estimate.storeComparison.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    estimate.storeComparison.forEachIndexed { index, store ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = store.storeName,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = String.format("%.2f €", store.totalCost),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (index == 0) MaterialTheme.colorScheme.primary
                                       else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyProductsSheet(
    products: List<OffProductEntity>,
    onDismiss: () -> Unit,
    onAddToList: (OffProductEntity) -> Unit,
    onRemove: (OffProductEntity) -> Unit,
    onScan: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.my_products_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onScan) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.widthIn(min = 6.dp))
                    Text(stringResource(R.string.shopping_catalog_scan))
                }
            }
            HorizontalDivider()
            if (products.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.shopping_catalog_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(products, key = { it.id }) { product ->
                        CatalogProductCard(
                            product = product,
                            onAddToList = { onAddToList(product) },
                            onRemove = { onRemove(product) },
                        )
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun CatalogProductCard(
    product: OffProductEntity,
    onAddToList: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = product.name.ifBlank { product.barcode },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (product.brand.isNotBlank()) {
                    Text(
                        text = product.brand,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = buildString {
                        if (product.kcalPerUnit > 0) append("${product.kcalPerUnit.toInt()} kcal · ")
                        append(stringResource(R.string.shopping_macro_protein, product.proteins.toInt()))
                        append(stringResource(R.string.shopping_macro_fat, product.fats.toInt()))
                        append(stringResource(R.string.shopping_macro_carbs, product.carbs.toInt()))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onAddToList) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.shopping_catalog_add),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.shopping_catalog_remove),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
fun ScannedProductDialog(
    product: OffProductEntity,
    activeStore: StoreEntity?,
    userAllergies: List<String> = emptyList(),
    onAddToList: () -> Unit,
    onSaveToCatalog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val matchedAllergens = remember(product, userAllergies) {
        com.helga.android.data.util.AllergyChecker.hasAllergens(product, userAllergies)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "📦 ${product.name}") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Nährwerte (pro 100 g) – übersichtlich in einer Karte gruppiert
                if (product.kcalPerUnit > 0 || product.proteins > 0 ||
                    product.fats > 0 || product.carbs > 0
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = stringResource(R.string.shopping_nutrients_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            if (product.kcalPerUnit > 0) {
                                NutrientRow(label = stringResource(R.string.shopping_nutrient_energy), value = "${product.kcalPerUnit.toInt()} kcal")
                            }
                            if (product.proteins > 0) {
                                NutrientRow(label = stringResource(R.string.shopping_nutrient_protein), value = "${product.proteins.toInt()} g")
                            }
                            if (product.fats > 0) {
                                NutrientRow(label = stringResource(R.string.shopping_nutrient_fat), value = "${product.fats.toInt()} g")
                            }
                            if (product.carbs > 0) {
                                NutrientRow(label = stringResource(R.string.shopping_nutrient_carbs), value = "${product.carbs.toInt()} g")
                            }
                        }
                    }
                }

                // Brand
                if (product.brand.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.shopping_brand),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = product.brand,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Badges
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (product.vegan == 1) {
                        SuggestionChip(
                            onClick = {},
                            label = { Text(stringResource(R.string.shopping_vegan)) },
                        )
                    }
                    if (product.vegetarian == 1) {
                        SuggestionChip(
                            onClick = {},
                            label = { Text(stringResource(R.string.shopping_vegetarian)) },
                        )
                    }
                    if (product.isOrganic == 1) {
                        SuggestionChip(
                            onClick = {},
                            label = { Text(stringResource(R.string.shopping_organic)) },
                        )
                    }
                    if (product.ecoScore.isNotBlank()) {
                        SuggestionChip(
                            onClick = {},
                            label = { Text(stringResource(R.string.shopping_ecoscore, product.ecoScore.uppercase())) },
                        )
                    }
                    if (product.nova > 0) {
                        SuggestionChip(
                            onClick = {},
                            label = { Text(stringResource(R.string.shopping_nova, product.nova)) },
                        )
                    }
                }

                // Additive
                if (product.additives.isNotBlank() && product.additives != "[]") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.shopping_additives),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = product.additives,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Persönliche Allergie-Warnung: prüft die enthaltenen Allergene gegen die
                // in den Einstellungen hinterlegte Allergieliste des Nutzers.
                if (matchedAllergens.isNotEmpty()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = stringResource(R.string.shopping_allergens_yours),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            )
                            Text(
                                text = matchedAllergens.joinToString(", "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                } else if (product.allergenes.isNotBlank() && product.allergenes != "[]") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.shopping_allergens_contained),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            )
                            Text(
                                text = product.allergenes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSaveToCatalog) {
                Text(if (product.isFavorite == 1) stringResource(R.string.shopping_catalog_in) else stringResource(R.string.shopping_catalog_to))
            }
        },
        dismissButton = {
            TextButton(onClick = onAddToList) {
                Text(stringResource(R.string.shopping_catalog_to_list))
            }
        },
        modifier = Modifier.widthIn(max = 400.dp),
    )
}

@Composable
private fun NutrientRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
