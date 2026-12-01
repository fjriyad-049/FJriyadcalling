package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PhoneForwarded
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import com.example.data.model.CallerNumber
import com.example.data.model.GatewayProvider
import com.example.data.model.MinuteOffer
import com.example.data.model.ProviderConfig
import com.example.data.model.RechargeRequest
import com.example.data.model.RechargeStatus
import com.example.data.model.RechargeVoucher
import com.example.data.model.UiState
import com.example.data.model.UserAccount
import com.example.ui.theme.MonoFontFamily

@Composable
fun ProviderConsoleScreen(
    offersState: UiState<List<MinuteOffer>>,
    numbersState: UiState<List<CallerNumber>>,
    requestsState: UiState<List<RechargeRequest>>,
    vouchersState: UiState<List<RechargeVoucher>>,
    usersState: UiState<List<UserAccount>>,
    configState: UiState<ProviderConfig>,
    isBusy: Boolean,
    onSaveOffer: (MinuteOffer, () -> Unit) -> Unit,
    onToggleOffer: (String, Boolean) -> Unit,
    onDeleteOffer: (String) -> Unit,
    onAddCallerNumber: (String, String, () -> Unit) -> Unit,
    onToggleCallerNumber: (String, Boolean) -> Unit,
    onDeleteCallerNumber: (String) -> Unit,
    onCreateVoucher: (String, Long, Long, (String) -> Unit) -> Unit,
    onApproveRequest: (RechargeRequest) -> Unit,
    onRejectRequest: (String) -> Unit,
    onCreditUser: (String, Long, Long, () -> Unit) -> Unit,
    onSaveConfig: (ProviderConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var editingOffer by remember { mutableStateOf<MinuteOffer?>(null) }
    var showNewOfferDialog by remember { mutableStateOf(false) }
    var showAddNumberDialog by remember { mutableStateOf(false) }
    var showCreateVoucherDialog by remember { mutableStateOf(false) }
    var creditingUser by remember { mutableStateOf<UserAccount?>(null) }

    val offers = (offersState as? UiState.Success)?.data.orEmpty()
    val numbers = (numbersState as? UiState.Success)?.data.orEmpty()
    val requests = (requestsState as? UiState.Success)?.data.orEmpty()
    val vouchers = (vouchersState as? UiState.Success)?.data.orEmpty()
    val users = (usersState as? UiState.Success)?.data.orEmpty()
    val config = (configState as? UiState.Success)?.data ?: ProviderConfig()

    val tabs = remember {
        listOf("অফার প্যাক", "নাম্বার পুল", "রিচার্জ ও পিন", "সেটিংস ও শেয়ার")
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 16.dp,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.testTag("provider_tab_$index")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            when (selectedTab) {
                0 -> OffersAdminTab(
                    offers = offers,
                    onAddOffer = { showNewOfferDialog = true },
                    onEditOffer = { editingOffer = it },
                    onToggleOffer = onToggleOffer,
                    onDeleteOffer = onDeleteOffer
                )

                1 -> CallerPoolAdminTab(
                    numbers = numbers,
                    onAddNumber = { showAddNumberDialog = true },
                    onToggleNumber = onToggleCallerNumber,
                    onDeleteNumber = onDeleteCallerNumber
                )

                2 -> RechargesAdminTab(
                    requests = requests,
                    vouchers = vouchers,
                    users = users,
                    isBusy = isBusy,
                    onCreateVoucher = { showCreateVoucherDialog = true },
                    onApprove = onApproveRequest,
                    onReject = onRejectRequest,
                    onOpenCreditUser = { creditingUser = it }
                )

                3 -> ProviderSettingsShareTab(
                    config = config,
                    isBusy = isBusy,
                    onSaveConfig = onSaveConfig
                )
            }
        }
    }

    if (showNewOfferDialog || editingOffer != null) {
        OfferEditorDialog(
            initialOffer = editingOffer,
            isBusy = isBusy,
            onDismiss = {
                showNewOfferDialog = false
                editingOffer = null
            },
            onSave = { offer ->
                onSaveOffer(offer) {
                    showNewOfferDialog = false
                    editingOffer = null
                }
            }
        )
    }

    if (showAddNumberDialog) {
        AddCallerNumberDialog(
            isBusy = isBusy,
            onDismiss = { showAddNumberDialog = false },
            onAdd = { phone, label ->
                onAddCallerNumber(phone, label) { showAddNumberDialog = false }
            }
        )
    }

    if (showCreateVoucherDialog) {
        CreateVoucherDialog(
            isBusy = isBusy,
            onDismiss = { showCreateVoucherDialog = false },
            onCreate = { code, mins, sms ->
                onCreateVoucher(code, mins, sms) { showCreateVoucherDialog = false }
            }
        )
    }

    creditingUser?.let { target ->
        DirectCreditUserDialog(
            user = target,
            isBusy = isBusy,
            onDismiss = { creditingUser = null },
            onCredit = { mins, sms ->
                onCreditUser(target.userId, mins, sms) { creditingUser = null }
            }
        )
    }
}

@Composable
private fun OffersAdminTab(
    offers: List<MinuteOffer>,
    onAddOffer: () -> Unit,
    onEditOffer: (MinuteOffer) -> Unit,
    onToggleOffer: (String, Boolean) -> Unit,
    onDeleteOffer: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(
                onClick = onAddOffer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("add_offer_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("নতুন মিনিট অফার লিখে সাজান")
            }
        }

        items(offers, key = { it.id }) { offer ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(offer.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${offer.minutes} মিনিট • ${offer.smsCount} SMS • ৳${offer.priceBdt} • ক্রম #${offer.sortOrder}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = offer.active,
                            onCheckedChange = { onToggleOffer(offer.id, it) }
                        )
                    }
                    if (offer.description.isNotBlank()) {
                        Text(
                            text = offer.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        IconButton(onClick = { onEditOffer(offer) }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "এডিট করুন")
                        }
                        IconButton(onClick = { onDeleteOffer(offer.id) }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "মুছুন",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallerPoolAdminTab(
    numbers: List<CallerNumber>,
    onAddNumber: () -> Unit,
    onToggleNumber: (String, Boolean) -> Unit,
    onDeleteNumber: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ভার্চুয়াল কলার-আইডি পুল",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "একাধিক নাম্বার যুক্ত করলে প্রতি আউটগোয়িং কলে ভিন্ন নাম্বার যাবে এবং আসল নাম্বার গোপন থাকবে।",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onAddNumber,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("add_caller_number_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.PhoneForwarded, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("নতুন ভার্চুয়াল নাম্বার যুক্ত করুন")
                }
            }
        }

        items(numbers, key = { it.id }) { number ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = number.phoneNumber,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily)
                        )
                        Text(
                            text = "${number.countryLabel} • ব্যবহৃত ${number.usageCount} বার",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = number.active,
                        onCheckedChange = { onToggleNumber(number.id, it) }
                    )
                    IconButton(onClick = { onDeleteNumber(number.id) }) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "নাম্বার মুছুন",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RechargesAdminTab(
    requests: List<RechargeRequest>,
    vouchers: List<RechargeVoucher>,
    users: List<UserAccount>,
    isBusy: Boolean,
    onCreateVoucher: () -> Unit,
    onApprove: (RechargeRequest) -> Unit,
    onReject: (String) -> Unit,
    onOpenCreditUser: (UserAccount) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val pending = requests.filter { RechargeStatus.fromRaw(it.status) == RechargeStatus.PENDING }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Button(
                onClick = onCreateVoucher,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("create_voucher_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("অটো-রিচার্জ ভাউচার পিন তৈরি করুন")
            }
        }

        if (pending.isNotEmpty()) {
            item {
                Text("অপেক্ষমাণ রিচার্জ অনুরোধ (${pending.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(pending, key = { it.id }) { req ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${req.userName} (${req.userEmail})", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${req.offerTitle} • +${req.minutes}m • ৳${req.amountBdt} • ${req.paymentMethod} (${req.trxId})",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onApprove(req) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("অনুমোদন")
                            }
                            OutlinedButton(
                                onClick = { onReject(req.id) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("বাতিল")
                            }
                        }
                    }
                }
            }
        }

        if (vouchers.isNotEmpty()) {
            item {
                Text("ভাউচার পিন তালিকা", style = MaterialTheme.typography.titleMedium)
            }
            items(vouchers.take(15), key = { it.id }) { v ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = v.code,
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                                color = if (v.redeemed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${v.minutes} মিনিট + ${v.smsCount} SMS • ${if (v.redeemed) "ব্যবহৃত" else "সক্রিয়"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!v.redeemed) {
                            IconButton(onClick = { clipboard.setText(AnnotatedString(v.code)) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "পিন কপি করুন")
                            }
                        }
                    }
                }
            }
        }

        if (users.isNotEmpty()) {
            item {
                Text("শেয়ার করা ইউজার সমূহ (${users.size})", style = MaterialTheme.typography.titleMedium)
            }
            items(users, key = { it.userId }) { u ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(u.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(u.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "ব্যালেন্স: ${u.minutesBalance}m • ${u.smsBalance} SMS",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedButton(onClick = { onOpenCreditUser(u) }) {
                            Text("+ ব্যালেন্স")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderSettingsShareTab(
    config: ProviderConfig,
    isBusy: Boolean,
    onSaveConfig: (ProviderConfig) -> Unit
) {
    val context = LocalContext.current
    var providerName by remember { mutableStateOf(config.providerName) }
    var bkash by remember { mutableStateOf(config.bkashNumber) }
    var nagad by remember { mutableStateOf(config.nagadNumber) }
    var supportPhone by remember { mutableStateOf(config.supportPhone) }
    var gatewayProvider by remember { mutableStateOf(GatewayProvider.fromRaw(config.gatewayProvider)) }
    var customWebhookUrl by remember { mutableStateOf(config.customWebhookUrl) }
    var telnyxConnectionId by remember { mutableStateOf(config.telnyxConnectionId) }
    var voiceBridgeUrl by remember { mutableStateOf(config.voiceBridgeUrl) }
    var shareMessage by remember { mutableStateOf(config.shareMessage) }
    var autoApprove by remember { mutableStateOf(config.autoApproveRecharge) }
    var rotateCaller by remember { mutableStateOf(config.rotateCallerId) }

    LaunchedEffect(config) {
        providerName = config.providerName
        bkash = config.bkashNumber
        nagad = config.nagadNumber
        supportPhone = config.supportPhone
        gatewayProvider = GatewayProvider.fromRaw(config.gatewayProvider)
        customWebhookUrl = config.customWebhookUrl
        telnyxConnectionId = config.telnyxConnectionId
        voiceBridgeUrl = config.voiceBridgeUrl
        shareMessage = config.shareMessage
        autoApprove = config.autoApproveRecharge
        rotateCaller = config.rotateCallerId
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Share with Customers Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "অন্য ইউজারের সাথে শেয়ার করুন",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "অ্যাপটি শেয়ার করলে তারা Google দিয়ে লগইন করে আপনার সাজানো মিনিট অফার ও অটো-রিচার্জ ব্যবহার করতে পারবে।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            val shareText = buildString {
                                append(shareMessage.ifBlank { "FJRiyad Calling দিয়ে ইন্টারনেটে যেকোনো অফলাইন নাম্বারে কথা বলুন ও SMS করুন — সিম রিচার্জ ছাড়াই!" })
                                if (bkash.isNotBlank()) append("\nbKash: $bkash")
                                if (nagad.isNotBlank()) append("\nNagad: $nagad")
                            }
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "$providerName - FJRiyad Calling")
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(intent, "FJRiyad Calling শেয়ার করুন"))
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("share_app_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("ইউজারদের কাছে ইনভাইট শেয়ার করুন")
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("অটোমেটিক রিচার্জ অনুমোদন", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "চালু থাকলে ইউজাররা অফার কিনলেই সাথে সাথে মিনিট ক্রেডিট হবে।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = autoApprove, onCheckedChange = { autoApprove = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("অটো-রোটেট কলার আইডি", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "প্রতি কলে পুল থেকে ভিন্ন ভার্চুয়াল নাম্বার ব্যবহার করবে।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = rotateCaller, onCheckedChange = { rotateCaller = it })
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("কল ও SMS গেটওয়ে পদ্ধতি নির্বাচন", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Twilio ছাড়াও নিজস্ব VoIP/SIP সার্ভার (Asterisk/FreeSWITCH/MagnusBilling/GoIP), Plivo অথবা Telnyx ব্যবহার করতে পারবেন।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GatewayProvider.entries.forEach { option ->
                            FilterChip(
                                selected = gatewayProvider == option,
                                onClick = { gatewayProvider = option },
                                label = { Text(option.label) },
                                modifier = Modifier.testTag("gateway_option_${option.name}")
                            )
                        }
                    }

                    when (gatewayProvider) {
                        GatewayProvider.DEVICE_CARRIER -> {
                            Text(
                                "ফোনের নিজস্ব সিম ডায়ালার ও SMS অ্যাপ ব্যবহার করবে (এতে সিম ব্যালেন্স কাটবে এবং নিজের সিম নাম্বার দেখাবে)।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        GatewayProvider.SANDBOX_PREVIEW -> {
                            Text(
                                "সিম ব্যালেন্স বা বাইরের অ্যাকাউন্ট ছাড়াই Viber Out স্টাইলের কল স্ক্রিন, মাইক ও মিনিট সিস্টেম পরীক্ষা করার মোড। বাস্তব অফলাইন ফোনে কথা বলতে নিজস্ব VoIP/SIP বা ক্যারিয়ার গেটওয়ে নির্বাচন করুন।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        GatewayProvider.CUSTOM_WEBHOOK -> {
                            OutlinedTextField(
                                value = customWebhookUrl,
                                onValueChange = { customWebhookUrl = it.take(300) },
                                label = { Text("নিজস্ব VoIP / SIP / WebSocket URL *") },
                                placeholder = { Text("wss://sip.yourdomain.com/audio বা https://.../dispatch") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("custom_webhook_url_input")
                            )
                            Text(
                                "wss:// দিলে সরাসরি মাইক্রোফোন-স্পিকার ভয়েস স্ট্রিম চালু হবে; https:// দিলে JSON {type, from, to, message} পাঠাবে। টোকেনের জন্য Secrets-এ CUSTOM_GATEWAY_TOKEN সেট করুন।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        GatewayProvider.PLIVO -> {
                            OutlinedTextField(
                                value = voiceBridgeUrl,
                                onValueChange = { voiceBridgeUrl = it.take(300) },
                                label = { Text("Plivo Answer XML URL (ঐচ্ছিক)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Secrets প্যানেলে PLIVO_AUTH_ID ও PLIVO_AUTH_TOKEN সেট করুন।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        GatewayProvider.TELNYX -> {
                            OutlinedTextField(
                                value = telnyxConnectionId,
                                onValueChange = { telnyxConnectionId = it.take(100) },
                                label = { Text("Telnyx Call Control Connection ID *") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Secrets প্যানেলে TELNYX_API_KEY সেট করুন।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        GatewayProvider.TWILIO -> {
                            OutlinedTextField(
                                value = voiceBridgeUrl,
                                onValueChange = { voiceBridgeUrl = it.take(300) },
                                label = { Text("কাস্টম TwiML ভয়েস ব্রিজ URL (ঐচ্ছিক)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "Secrets প্যানেলে TWILIO_ACCOUNT_SID ও TWILIO_AUTH_TOKEN সেট করুন।",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = providerName,
                    onValueChange = { providerName = it.take(60) },
                    label = { Text("প্রভাইডার নাম") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bkash,
                    onValueChange = { bkash = it.take(30) },
                    label = { Text("bKash পেমেন্ট নাম্বার") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nagad,
                    onValueChange = { nagad = it.take(30) },
                    label = { Text("Nagad পেমেন্ট নাম্বার") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = supportPhone,
                    onValueChange = { supportPhone = it.take(30) },
                    label = { Text("সাপোর্ট যোগাযোগ নাম্বার") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = shareMessage,
                    onValueChange = { shareMessage = it.take(300) },
                    label = { Text("শেয়ার ইনভাইট মেসেজ") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onSaveConfig(
                            ProviderConfig(
                                providerName = providerName,
                                supportPhone = supportPhone,
                                bkashNumber = bkash,
                                nagadNumber = nagad,
                                autoApproveRecharge = autoApprove,
                                rotateCallerId = rotateCaller,
                                gatewayProvider = gatewayProvider.name,
                                customWebhookUrl = customWebhookUrl,
                                telnyxConnectionId = telnyxConnectionId,
                                voiceBridgeUrl = voiceBridgeUrl,
                                shareMessage = shareMessage
                            )
                        )
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_provider_config_button")
                ) {
                    Text("সেটিংস সেভ করুন")
                }
            }
        }
    }
}
