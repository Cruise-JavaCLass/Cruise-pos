package com.example.cruise_pos

import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cruise.pos.shared.core.network.ApiResult
import com.cruise.pos.shared.data.local.entity.TransactionEntity
import com.cruise.pos.shared.data.local.entity.TransactionSyncStatus
import com.cruise.pos.shared.data.repository.ShiftRepository
import com.cruise.pos.shared.data.repository.ShiftRepositoryImpl
import com.cruise.pos.shared.domain.model.CashDenomination
import com.cruise.pos.shared.domain.model.CashDropRequest
import com.cruise.pos.shared.domain.model.ConfiguredCartItem
import com.cruise.pos.shared.domain.model.HardwareScannerConfig
import com.cruise.pos.shared.domain.model.MenuCategory
import com.cruise.pos.shared.domain.model.MenuItem
import com.cruise.pos.shared.domain.model.ShiftRecord
import com.cruise.pos.shared.domain.model.ShiftStatus
import com.example.cruise_pos.auth.AuthMethod
import com.example.cruise_pos.auth.SupervisorAuthModal
import com.example.cruise_pos.ui.catalog.CatalogMenuScreen
import com.example.cruise_pos.ui.scanner.HardwareScannerConfigScreen
import com.example.cruise_pos.ui.shift.CashDropDeclarationDialog
import com.example.cruise_pos.ui.sync.PendingQueueInspectionScreen
import com.example.cruise_pos.ui.theme.CruiseposTheme
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val CruiseNavy = Color(0xFF102A43)
private val CruiseGold = Color(0xFFC5A572)
private val CruiseIvory = Color(0xFFF7F4ED)
private val CruiseBorder = Color(0xFFE5E0D7)
private val CruiseMuted = Color(0xFF627D98)

enum class PosTab(val label: String) {
    CATALOG("Thực đơn"),
    SYNC("Đồng bộ")
}

class MainActivity : ComponentActivity() {
    private var nfcAdapter: NfcAdapter? = null
    private var scannedNfcUid by mutableStateOf<String?>(null)

    private val nfcReaderCallback = NfcAdapter.ReaderCallback { tag: Tag ->
        val uidHex = tag.id.joinToString("") { "%02X".format(it) }
        runOnUiThread {
            scannedNfcUid = uidHex
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        enableEdgeToEdge()
        setContent {
            CruiseposTheme {
                var authToken by rememberSaveable { mutableStateOf<String?>(null) }
                var selectedTab by rememberSaveable { mutableStateOf(PosTab.CATALOG) }

                if (authToken == null) {
                    PosLoginScreen(
                        onLoginSuccess = { token -> authToken = token },
                        onSkipOffline = { authToken = "" }
                    )
                } else {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = selectedTab == PosTab.CATALOG,
                                    onClick = { selectedTab = PosTab.CATALOG },
                                    icon = { Icon(Icons.Default.RestaurantMenu, contentDescription = "Thực đơn") },
                                    label = { Text("Thực đơn") }
                                )
                                NavigationBarItem(
                                    selected = selectedTab == PosTab.SYNC,
                                    onClick = { selectedTab = PosTab.SYNC },
                                    icon = { Icon(Icons.Default.Sync, contentDescription = "Đồng bộ") },
                                    label = { Text("Đồng bộ") }
                                )
                            }
                        }
                    ) { innerPadding ->
                        MainScreen(
                            authToken = authToken ?: "",
                            selectedTab = selectedTab,
                            onSelectTab = { selectedTab = it },
                            scannedNfcUid = scannedNfcUid,
                            onConsumeNfcUid = { scannedNfcUid = null },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: return
        if (adapter.isEnabled) {
            adapter.enableReaderMode(
                this,
                nfcReaderCallback,
                NfcAdapter.FLAG_READER_NFC_A or
                    NfcAdapter.FLAG_READER_NFC_B or
                    NfcAdapter.FLAG_READER_NFC_F or
                    NfcAdapter.FLAG_READER_NFC_V or
                    NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
                null
            )
        }
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableReaderMode(this)
    }
}

@Composable
fun MainScreen(
    authToken: String = "",
    selectedTab: PosTab = PosTab.CATALOG,
    onSelectTab: (PosTab) -> Unit = {},
    scannedNfcUid: String? = null,
    onConsumeNfcUid: () -> Unit = {},
    modifier: Modifier = Modifier,
    shiftRepository: ShiftRepository = remember { ShiftRepositoryImpl() }
) {
    var showAuthModal by remember { mutableStateOf(false) }
    var authResult by remember { mutableStateOf<String?>(null) }

    var showCashDropDialog by remember { mutableStateOf(false) }
    var dropResult by remember { mutableStateOf<String?>(null) }
    var currentDrawerCash by remember { mutableStateOf(1450.00) }
    var isSubmittingDrop by remember { mutableStateOf(false) }
    var dropErrorMessage by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    var scannerConfig by remember { mutableStateOf(HardwareScannerConfig()) }
    var isSyncing by remember { mutableStateOf(false) }
    var cartItems by remember { mutableStateOf<List<ConfiguredCartItem>>(emptyList()) }
    var showCartDetailDialog by remember { mutableStateOf(false) }
    var showCheckoutDialog by remember { mutableStateOf(false) }
    var checkoutCabin by remember { mutableStateOf("") }
    var checkoutError by remember { mutableStateOf<String?>(null) }
    var checkoutSuccessMsg by remember { mutableStateOf<String?>(null) }

    var categories by remember { mutableStateOf<List<MenuCategory>>(emptyList()) }
    var menuItems by remember { mutableStateOf<List<MenuItem>>(emptyList()) }
    var selectedStationId by remember { mutableStateOf<String?>(null) }
    val pendingTransactions = remember { emptyList<TransactionEntity>() }

    LaunchedEffect(authToken) {
        if (authToken.isNotBlank()) {
            try {
                val client = HttpClient(CIO)
                val catBody = client.get("http://localhost:3000/api/pos/categories") {
                    header("Authorization", "Bearer $authToken")
                }.bodyAsText()
                val body = client.get("http://localhost:3000/api/pos/products") {
                    header("Authorization", "Bearer $authToken")
                }.bodyAsText()
                client.close()

                val catRoot = Json.parseToJsonElement(catBody).jsonObject
                val catData = catRoot["data"]
                val catArr = when {
                    catData == null -> null
                    catData is kotlinx.serialization.json.JsonArray -> catData
                    else -> catData.jsonObject["content"]?.jsonArray
                }
                val loadedCategories = catArr?.mapIndexedNotNull { idx, el ->
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.content ?: return@mapIndexedNotNull null
                    val name = obj["name"]?.jsonPrimitive?.content ?: return@mapIndexedNotNull null
                    val order = obj["displayOrder"]?.jsonPrimitive?.intOrNull ?: (idx + 1)
                    MenuCategory(id = id, name = name, displayOrder = order)
                } ?: emptyList()

                val root = Json.parseToJsonElement(body).jsonObject
                val dataEl = root["data"]
                val contentArr = when {
                    dataEl == null -> null
                    dataEl is kotlinx.serialization.json.JsonArray -> dataEl
                    else -> dataEl.jsonObject["content"]?.jsonArray
                }
                if (contentArr != null) {
                    val loadedItems = contentArr.mapNotNull { el ->
                        val obj = el.jsonObject
                        val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val categoryId = obj["categoryId"]?.jsonPrimitive?.content ?: "cat-default"
                        val basePrice = obj["basePrice"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                        val isAvailable = obj["isAvailable"]?.jsonPrimitive?.booleanOrNull ?: true
                        val stockQuota = obj["stockQuantity"]?.jsonPrimitive?.intOrNull
                        val imageUrl = obj["imageUrl"]?.jsonPrimitive?.contentOrNull
                        MenuItem(
                            id = id,
                            categoryId = categoryId,
                            name = name,
                            basePrice = basePrice,
                            imageUrl = imageUrl,
                            isAvailable = isAvailable,
                            stockQuota = stockQuota
                        )
                    }
                    menuItems = loadedItems
                    categories = loadedCategories.ifEmpty {
                        loadedItems.map { it.categoryId }.distinct().mapIndexed { idx, catId ->
                            MenuCategory(id = catId, name = catId, displayOrder = idx + 1)
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep empty list if server is unreachable
            }
        }
    }

    val activeShift = remember {
        ShiftRecord(
            id = "shift-pool-101",
            cashierId = 12L,
            cashierName = "Roving Crew (Deck 9)",
            stationId = "STATION_POOL_BAR",
            status = ShiftStatus.OPEN,
            startingFloat = 300.0,
            openedAt = "2026-10-22T08:00:00Z"
        )
    }

    LaunchedEffect(activeShift) {
        shiftRepository.setCurrentShift(activeShift)
    }

    when (selectedTab) {
        PosTab.CATALOG -> {
            if (selectedStationId == null && categories.isNotEmpty()) {
                Column(
                    modifier = modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Chọn Quầy / Điểm Bán (POS Outlet)",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF102A43)
                    )
                    Text(
                        text = "Chọn khu vực làm việc để chỉ hiển thị đúng danh mục dịch vụ của quầy đó",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5A6578)
                    )
                    categories.sortedBy { it.displayOrder }.forEach { cat ->
                        Surface(
                            onClick = { selectedStationId = cat.id },
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, Color(0xFFE5E0D7)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF102A43)
                                )
                                Text(
                                    text = "Chọn →",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF397C80)
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = { selectedStationId = "ALL" },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Xem tất cả quầy")
                    }
                }
            } else {
                val activeCategories = if (selectedStationId == null || selectedStationId == "ALL") {
                    categories
                } else {
                    categories.filter { it.id == selectedStationId }
                }
                val activeMenuItems = if (selectedStationId == null || selectedStationId == "ALL") {
                    menuItems
                } else {
                    menuItems.filter { it.categoryId == selectedStationId }
                }
                val stationTitle = if (selectedStationId == "ALL") {
                    "Tất cả quầy"
                } else {
                    categories.firstOrNull { it.id == selectedStationId }?.name ?: "Quầy POS"
                }

                Column(modifier = modifier.fillMaxSize()) {
                    if (categories.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Quầy: $stationTitle",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF102A43)
                            )
                            TextButton(onClick = { selectedStationId = null }) {
                                Text("Đổi quầy")
                            }
                        }
                    }
                    CatalogMenuScreen(
                        categories = activeCategories,
                        menuItems = activeMenuItems,
                        onAddToCart = { newItem ->
                            val existing = cartItems.find { it.menuItem.id == newItem.menuItem.id }
                            cartItems = if (existing != null) {
                                cartItems.map {
                                    if (it.menuItem.id == newItem.menuItem.id) it.copy(quantity = it.quantity + newItem.quantity) else it
                                }
                            } else {
                                cartItems + newItem
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )

                if (cartItems.isNotEmpty()) {
                    val totalQty = cartItems.sumOf { it.quantity }
                    val totalPrice = cartItems.sumOf { it.menuItem.basePrice * it.quantity }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                        color = CruiseNavy,
                        shadowElevation = 8.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            cartItems.take(3).forEach { cartItem ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val thumbBitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
                                        initialValue = null,
                                        key1 = cartItem.menuItem.imageUrl
                                    ) {
                                        val url = cartItem.menuItem.imageUrl
                                        if (!url.isNullOrBlank()) {
                                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                try {
                                                    val resolved = if (url.startsWith("/")) "http://localhost:3000$url" else url
                                                    java.net.URL(resolved).openStream().use { s ->
                                                        android.graphics.BitmapFactory.decodeStream(s)?.asImageBitmap()
                                                    }
                                                } catch (_: Exception) { null }
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (thumbBitmap != null) {
                                            androidx.compose.foundation.Image(
                                                bitmap = thumbBitmap!!,
                                                contentDescription = cartItem.menuItem.name,
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text("🍽️", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = cartItem.menuItem.name,
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            onClick = {
                                                cartItems = if (cartItem.quantity <= 1) {
                                                    cartItems.filterNot { it.menuItem.id == cartItem.menuItem.id }
                                                } else {
                                                    cartItems.map {
                                                        if (it.menuItem.id == cartItem.menuItem.id) it.copy(quantity = it.quantity - 1) else it
                                                    }
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                        ) { Text("-", color = Color(0xFFD4AF37), fontWeight = FontWeight.Bold) }
                                        Text("${cartItem.quantity}", color = Color.White, fontWeight = FontWeight.Bold)
                                        TextButton(
                                            onClick = {
                                                cartItems = cartItems.map {
                                                    if (it.menuItem.id == cartItem.menuItem.id) it.copy(quantity = it.quantity + 1) else it
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                        ) { Text("+", color = Color(0xFFD4AF37), fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }
                            if (cartItems.size > 3) {
                                Text(
                                    text = "+ ${cartItems.size - 3} món khác...",
                                    color = Color.White.copy(alpha = 0.7f),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.clickable { showCartDetailDialog = true }
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("🛒 $totalQty món", color = Color.White, fontWeight = FontWeight.Bold)
                                    Text("Tổng: $${"%.2f".format(totalPrice)}", color = Color(0xFFD4AF37), style = MaterialTheme.typography.bodySmall)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { cartItems = emptyList() }) {
                                        Text("Xóa", color = Color.White.copy(alpha = 0.8f))
                                    }
                                    Button(
                                        onClick = { showCheckoutDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB89352))
                                    ) {
                                        Text("Thanh toán", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        PosTab.SYNC -> {
            PendingQueueInspectionScreen(
                pendingTransactions = pendingTransactions,
                isSyncing = isSyncing,
                onManualSyncTrigger = {
                    coroutineScope.launch {
                        isSyncing = true
                        delay(800)
                        isSyncing = false
                    }
                },
                onBack = { onSelectTab(PosTab.CATALOG) },
                modifier = modifier
            )
        }
    }

    if (showCashDropDialog) {
        CashDropDeclarationDialog(
            shift = activeShift,
            currentDrawerCash = currentDrawerCash,
            isSubmitting = isSubmittingDrop,
            serverErrorMessage = dropErrorMessage,
            onDismiss = {
                showCashDropDialog = false
                dropErrorMessage = null
            },
            onConfirmDrop = { amount, witnessId, _, _, _ ->
                currentDrawerCash = (currentDrawerCash - amount).coerceAtLeast(0.0)
                dropResult = "Dropped $${"%.2f".format(amount)} • Witness: $witnessId • Remaining: $${"%.2f".format(currentDrawerCash)}"
                showCashDropDialog = false
            }
        )
    }

    if (showAuthModal) {
        SupervisorAuthModal(
            onDismiss = { showAuthModal = false },
            onAuthenticated = { managerId, method ->
                authResult = "${method.name} Manager: $managerId"
                showAuthModal = false
            }
        )
    }

    if (showCartDetailDialog) {
        val totalPrice = cartItems.sumOf { it.menuItem.basePrice * it.quantity }
        AlertDialog(
            onDismissRequest = { showCartDetailDialog = false },
            title = { Text("🛒 Chi tiết giỏ hàng", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    cartItems.forEach { cartItem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cartItem.menuItem.name, fontWeight = FontWeight.SemiBold)
                                Text("$${"%.2f".format(cartItem.menuItem.basePrice)} x ${cartItem.quantity}", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    cartItems = if (cartItem.quantity <= 1) {
                                        cartItems.filterNot { it.menuItem.id == cartItem.menuItem.id }
                                    } else {
                                        cartItems.map {
                                            if (it.menuItem.id == cartItem.menuItem.id) it.copy(quantity = it.quantity - 1) else it
                                        }
                                    }
                                }) { Text("-") }
                                Text("${cartItem.quantity}", fontWeight = FontWeight.Bold)
                                TextButton(onClick = {
                                    cartItems = cartItems.map {
                                        if (it.menuItem.id == cartItem.menuItem.id) it.copy(quantity = it.quantity + 1) else it
                                    }
                                }) { Text("+") }
                            }
                        }
                    }
                    HorizontalDivider()
                    Text("Tổng cộng: $${"%.2f".format(totalPrice)}", fontWeight = FontWeight.Bold, color = CruiseNavy)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCartDetailDialog = false
                        showCheckoutDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CruiseNavy)
                ) {
                    Text("Thanh toán")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCartDetailDialog = false }) {
                    Text("Đóng")
                }
            }
        )
    }

    if (showCheckoutDialog) {
        val totalPrice = cartItems.sumOf { it.menuItem.basePrice * it.quantity }
        var paymentMethod by remember { mutableStateOf("QR") }
        var cabinCheckStatus by remember { mutableStateOf<String?>(null) }
        var isCheckingCabin by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCheckoutDialog = false },
            title = { Text("Thanh toán hóa đơn phòng", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Số món: ${cartItems.sumOf { it.quantity }} • Tổng tiền: $${"%.2f".format(totalPrice)}", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = paymentMethod == "QR",
                            onClick = { paymentMethod = "QR" },
                            label = { Text("📷 Quét QR") }
                        )
                        FilterChip(
                            selected = paymentMethod == "RFID",
                            onClick = { paymentMethod = "RFID" },
                            label = { Text("💳 Quẹt RFID") }
                        )
                    }
                    val triggerCabinCheck: (String) -> Unit = { rawCode ->
                        val code = rawCode.trim()
                        if (code.isBlank()) {
                            checkoutError = "Nhập mã trước khi kiểm tra"
                        } else {
                            coroutineScope.launch {
                                isCheckingCabin = true
                                cabinCheckStatus = null
                                try {
                                    val client = HttpClient(CIO)
                                    val encodedCode = java.net.URLEncoder.encode(code, "UTF-8")
                                    val resp = client.get("http://localhost:3000/api/pos/folios/cabin/$encodedCode") {
                                        if (authToken.isNotBlank()) header("Authorization", "Bearer $authToken")
                                    }
                                    val body = resp.bodyAsText()
                                    val json = Json.parseToJsonElement(body).jsonObject
                                    val ok = json["success"]?.jsonPrimitive?.booleanOrNull == true
                                    if (ok) {
                                        cabinCheckStatus = "✅ Phòng $code hợp lệ"
                                    } else {
                                        val paxResp = client.get("http://localhost:3000/api/activities/passengers/embarkation/lookup?keyword=$encodedCode") {
                                            if (authToken.isNotBlank()) header("Authorization", "Bearer $authToken")
                                        }.bodyAsText()
                                        val paxJson = Json.parseToJsonElement(paxResp).jsonObject
                                        val paxData = paxJson["data"]?.jsonObject
                                        if (paxData != null) {
                                            val paxName = paxData["fullName"]?.jsonPrimitive?.contentOrNull ?: code
                                            val paxCabin = paxData["cabinNumber"]?.jsonPrimitive?.contentOrNull ?: code
                                            if (paxCabin.isNotBlank()) checkoutCabin = paxCabin
                                            cabinCheckStatus = "✅ $paxName (Phòng $paxCabin)"
                                        } else {
                                            val pagedResp = client.get("http://localhost:3000/api/activities/passengers/tour/1/paged?keyword=$encodedCode&size=5") {
                                                if (authToken.isNotBlank()) header("Authorization", "Bearer $authToken")
                                            }.bodyAsText()
                                            val pagedJson = Json.parseToJsonElement(pagedResp).jsonObject
                                            val firstPax = pagedJson["data"]?.jsonObject?.get("content")?.jsonArray?.firstOrNull()?.jsonObject
                                            if (firstPax != null) {
                                                val paxName = firstPax["fullName"]?.jsonPrimitive?.contentOrNull ?: code
                                                val paxCabin = firstPax["cabinNumber"]?.jsonPrimitive?.contentOrNull ?: code
                                                if (paxCabin.isNotBlank()) checkoutCabin = paxCabin
                                                cabinCheckStatus = "✅ $paxName (Phòng $paxCabin)"
                                            } else {
                                                cabinCheckStatus = "❌ Không tìm thấy $code"
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    cabinCheckStatus = "⚠️ Không kiểm tra được: ${e.message}"
                                }
                                isCheckingCabin = false
                            }
                        }
                    }
                    LaunchedEffect(scannedNfcUid, showCheckoutDialog, paymentMethod) {
                        if (showCheckoutDialog && paymentMethod == "RFID" && scannedNfcUid != null) {
                            val uid = scannedNfcUid
                            checkoutCabin = uid
                            checkoutError = null
                            cabinCheckStatus = null
                            onConsumeNfcUid()
                            triggerCabinCheck(uid)
                        }
                    }
                    if (paymentMethod == "RFID") {
                        Text(
                            text = "Chạm thẻ RFID/NFC vào mặt lưng điện thoại để quét tự động",
                            style = MaterialTheme.typography.bodySmall,
                            color = CruiseMuted
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = checkoutCabin,
                            onValueChange = {
                                checkoutCabin = it
                                checkoutError = null
                                cabinCheckStatus = null
                            },
                            label = {
                                Text(if (paymentMethod == "QR") "Mã QR / Số phòng" else "Mã thẻ RFID / Số phòng")
                            },
                            singleLine = true,
                            isError = checkoutError != null,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { triggerCabinCheck(checkoutCabin) },
                            enabled = !isCheckingCabin,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB89352))
                        ) {
                            Text(if (isCheckingCabin) "..." else "Kiểm tra")
                        }
                    }
                    cabinCheckStatus?.let { status ->
                        Text(status, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                    checkoutError?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cabin = checkoutCabin.trim()
                        if (!cabin.matches(Regex("^[A-Za-z0-9-]{3,16}$"))) {
                            checkoutError = "Vui lòng nhập mã $paymentMethod hoặc số phòng hợp lệ"
                        } else {
                            coroutineScope.launch {
                                try {
                                    val client = HttpClient(CIO)
                                    val itemsJson = cartItems.joinToString(",") { ci ->
                                        val safeName = ci.menuItem.name.replace("\"", "\\\"")
                                        val lineTotal = ci.menuItem.basePrice * ci.quantity
                                        """{"itemCode":"${ci.menuItem.id}","itemName":"$safeName","category":"FOOD_AND_BEVERAGE","quantity":${ci.quantity},"unitPrice":${ci.menuItem.basePrice},"totalPrice":$lineTotal}"""
                                    }
                                    val payload = """{"stationId":"POS-MOBILE-01","cashierId":"POS-MOBILE","cabinNumber":"$cabin","paymentMethod":"CABIN_FOLIO","currency":"USD","notes":"POS Mobile ($paymentMethod)","items":[$itemsJson]}"""
                                    val resp = client.post("http://localhost:3000/api/pos/transactions") {
                                        if (authToken.isNotBlank()) header("Authorization", "Bearer $authToken")
                                        contentType(io.ktor.http.ContentType.Application.Json)
                                        setBody(payload)
                                    }
                                    val respBody = resp.bodyAsText()
                                    client.close()
                                    val ok = resp.status.value in 200..299
                                    if (ok) {
                                        checkoutSuccessMsg = "Đã thanh toán ${"%.2f".format(totalPrice)} qua $paymentMethod (Phòng/Mã: $cabin)"
                                        cartItems = emptyList()
                                        checkoutCabin = ""
                                        checkoutError = null
                                        showCheckoutDialog = false
                                    } else {
                                        val msg = try { Json.parseToJsonElement(respBody).jsonObject["message"]?.jsonPrimitive?.contentOrNull } catch (_: Exception) { null }
                                        checkoutError = msg ?: "Lỗi thanh toán (HTTP ${resp.status.value})"
                                    }
                                } catch (e: Exception) {
                                    checkoutError = "Lỗi kết nối: ${e.message}"
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CruiseNavy)
                ) {
                    Text("Xác nhận")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCheckoutDialog = false }) {
                    Text("Hủy")
                }
            }
        )
    }

    checkoutSuccessMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { checkoutSuccessMsg = null },
            title = { Text("✅ Thanh toán thành công") },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = { checkoutSuccessMsg = null }) {
                    Text("Đóng")
                }
            }
        )
    }
}

@Composable
fun PosLoginScreen(
    onLoginSuccess: (String) -> Unit,
    onSkipOffline: () -> Unit
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val maritimeGold = Color(0xFFB89352)
    val warmCreamBg = Color(0xFFF5F2EB)
    val inputCreamBg = Color(0xFFF4F1EA)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(warmCreamBg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "⚓ GRAND PEARL",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = CruiseNavy
                    )
                )
                Text(
                    text = "POS TERMINAL • THỦY THỦ ĐOÀN",
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = maritimeGold,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Spacer(modifier = Modifier.height(24.dp))

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Tên đăng nhập / Email") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = inputCreamBg,
                        unfocusedContainerColor = inputCreamBg
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Mật khẩu") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = inputCreamBg,
                        unfocusedContainerColor = inputCreamBg
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                errorMessage?.let { msg ->
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(text = msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = {
                        scope.launch {
                            isLoading = true
                            errorMessage = null
                            try {
                                val client = HttpClient(CIO)
                                val respText = client.post("http://localhost:3000/api/auth/login") {
                                    contentType(ContentType.Application.Json)
                                    setBody("""{"usernameOrEmail":"${username.trim()}","password":"$password"}""")
                                }.bodyAsText()
                                client.close()

                                val root = Json.parseToJsonElement(respText).jsonObject
                                val dataObj = root["data"]?.jsonObject ?: root
                                val token = dataObj["accessToken"]?.jsonPrimitive?.content
                                    ?: dataObj["token"]?.jsonPrimitive?.content
                                if (!token.isNullOrBlank()) {
                                    onLoginSuccess(token)
                                } else {
                                    errorMessage = root["message"]?.jsonPrimitive?.content ?: "Đăng nhập thất bại"
                                }
                            } catch (e: Exception) {
                                errorMessage = "Không kết nối được server: ${e.message}"
                            }
                            isLoading = false
                        }
                    },
                    enabled = !isLoading && username.isNotBlank() && password.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CruiseNavy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(if (isLoading) "Đang đăng nhập..." else "Đăng nhập", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(onClick = onSkipOffline) {
                    Text("Bỏ qua (Dùng chế độ Offline)", color = CruiseNavy)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    CruiseposTheme {
        MainScreen()
    }
}
