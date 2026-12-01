package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.data.model.GatewayProvider
import com.example.data.model.ProviderConfig
import com.example.data.model.UiState
import com.example.data.remote.NetworkMonitor
import com.example.data.remote.TelecomGatewayService
import com.example.data.remote.VoipVoiceEngine
import com.example.data.repository.TelecomRepository
import com.example.ui.screens.ActiveCallScreen
import com.example.ui.screens.DialerScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.OffersRechargeScreen
import com.example.ui.screens.ProviderConsoleScreen
import com.example.ui.viewmodel.AloCallViewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun AppContent() {
    val context = LocalContext.current
    val firebaseReady = remember(context) {
        runCatching {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        }.getOrDefault(false)
    }

    if (!firebaseReady) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    Text(
                        text = "FJRiyad Calling",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.padding(6.dp))
                    Text(
                        text = "Firebase কনফিগারেশন (google-services.json) এই APK-তে যুক্ত নেই।\n\nসমাধান:\n১) AI Studio-র Settings > Generate APK থেকে সরাসরি APK নিন (ওখানে এটি আগে থেকেই যুক্ত আছে), অথবা\n২) GitHub রিপোর Settings > Secrets > Actions-এ GOOGLE_SERVICES_JSON নামে app/google-services.json-এর কনটেন্ট দিয়ে আবার Build Android APK রান করুন।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
        return
    }

    var currentUser by remember { mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull()) }

    DisposableEffect(Unit) {
        val authInstance = runCatching { Firebase.auth }.getOrNull()
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        authInstance?.addAuthStateListener(listener)
        onDispose { authInstance?.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {
            currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        })
    } else {
        key(user.uid) {
            AuthenticatedFJRiyadShell(
                currentUserId = user.uid,
                userDisplayName = user.displayName ?: "FJRiyad User",
                userEmail = user.email ?: ""
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedFJRiyadShell(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: AloCallViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                AloCallViewModel(
                    repository = TelecomRepository(db),
                    gatewayService = TelecomGatewayService(),
                    networkMonitor = NetworkMonitor(app),
                    voipVoiceEngine = VoipVoiceEngine(app),
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail
                )
            }
        }
    )

    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val isCustomerPreview by viewModel.isCustomerPreview.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val accountState by viewModel.userAccount.collectAsStateWithLifecycle()
    val configState by viewModel.providerConfig.collectAsStateWithLifecycle()
    val offersState by viewModel.minuteOffers.collectAsStateWithLifecycle()
    val numbersState by viewModel.callerNumbers.collectAsStateWithLifecycle()
    val logsState by viewModel.callLogs.collectAsStateWithLifecycle()
    val requestsState by viewModel.rechargeRequests.collectAsStateWithLifecycle()
    val vouchersState by viewModel.vouchers.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsers.collectAsStateWithLifecycle()
    val nextCaller by viewModel.nextRotatedCallerNumber.collectAsStateWithLifecycle()
    val internetStatus by viewModel.internetStatus.collectAsStateWithLifecycle()
    val activeCallSession by viewModel.activeCallSession.collectAsStateWithLifecycle()
    val micLevel by viewModel.micLevel.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val isSpeakerOn by viewModel.isSpeakerOn.collectAsStateWithLifecycle()

    var pendingDialNumber by remember { mutableStateOf<String?>(null) }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val number = pendingDialNumber
        pendingDialNumber = null
        if (!number.isNullOrBlank()) {
            viewModel.placeOutgoingCall(number)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.deviceActions.collect { action ->
            when (action) {
                is AloCallViewModel.DeviceAction.Dial -> {
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${action.phoneNumber}"))
                    runCatching { context.startActivity(intent) }
                }
                is AloCallViewModel.DeviceAction.Sms -> {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${action.phoneNumber}")).apply {
                        putExtra("sms_body", action.messageBody)
                    }
                    runCatching { context.startActivity(intent) }
                }
            }
        }
    }

    // Show Viber Out style full-screen VoIP Active Call UI when a call is active
    val callSession = activeCallSession
    if (callSession != null) {
        ActiveCallScreen(
            session = callSession,
            micLevel = micLevel,
            isMuted = isMuted,
            isSpeakerOn = isSpeakerOn,
            hasMicPermission = viewModel.hasRecordAudioPermission(),
            onToggleMute = viewModel::toggleMute,
            onToggleSpeaker = viewModel::toggleSpeaker,
            onPressDtmf = viewModel::pressDtmf,
            onEndCall = viewModel::endActiveCall
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "dialer"

    val showProviderTab = isAdmin && !isCustomerPreview
    val navItems = remember(showProviderTab) {
        buildList {
            add(NavDestinationItem("dialer", "ডায়ালার", Icons.Rounded.Call, Icons.Outlined.Call))
            add(NavDestinationItem("offers", "অফার ও রিচার্জ", Icons.Rounded.LocalOffer, Icons.Outlined.LocalOffer))
            add(NavDestinationItem("history", "হিস্ট্রি", Icons.Rounded.History, Icons.Outlined.History))
            if (showProviderTab) {
                add(NavDestinationItem("provider", "প্রভাইডার", Icons.Rounded.AdminPanelSettings, Icons.Outlined.AdminPanelSettings))
            }
        }
    }

    val providerName = (configState as? UiState.Success)?.data?.providerName
        ?: ProviderConfig().providerName

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = providerName,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = if (showProviderTab) "প্রভাইডার কনসোল মোড" else userDisplayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    actions = {
                        if (isAdmin) {
                            IconButton(
                                onClick = {
                                    viewModel.toggleCustomerPreview()
                                    if (!isCustomerPreview && currentRoute == "provider") {
                                        navController.navigate("dialer") {
                                            popUpTo("dialer") { inclusive = true }
                                        }
                                    }
                                },
                                modifier = Modifier.testTag("toggle_customer_preview_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = "কাস্টমার/প্রভাইডার ভিউ পরিবর্তন",
                                    tint = if (isCustomerPreview) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        IconButton(
                            onClick = { signOut(credentialManager, scope) },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "সাইন আউট"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (currentRoute != item.route) {
                                        navController.navigate(item.route) {
                                            popUpTo("dialer") { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag("nav_${item.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.weight(1f))
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (currentRoute != item.route) {
                                        navController.navigate(item.route) {
                                            popUpTo("dialer") { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag("rail_${item.route}")
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = "dialer",
                    modifier = Modifier.weight(1f)
                ) {
                    composable("dialer") {
                        val activeConfig = (configState as? UiState.Success)?.data ?: ProviderConfig()
                        val activeGateway = GatewayProvider.fromRaw(activeConfig.gatewayProvider)
                        DialerScreen(
                            accountState = accountState,
                            providerConfig = activeConfig,
                            nextCaller = nextCaller,
                            internetStatus = internetStatus,
                            isGatewayConfigured = viewModel.isGatewayConfiguredFor(activeConfig),
                            gatewayGuidance = viewModel.gatewayGuidanceFor(activeConfig),
                            isBusy = isBusy,
                            onRotateCallerId = viewModel::cycleNextCallerNumber,
                            onPlaceCall = { number ->
                                if (activeGateway != GatewayProvider.DEVICE_CARRIER &&
                                    !viewModel.hasRecordAudioPermission()
                                ) {
                                    pendingDialNumber = number
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    viewModel.placeOutgoingCall(number)
                                }
                            },
                            onSendSms = viewModel::sendOutgoingSms,
                            onNavigateToOffers = {
                                navController.navigate("offers") {
                                    popUpTo("dialer") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                    composable("offers") {
                        OffersRechargeScreen(
                            offersState = offersState,
                            configState = configState,
                            requestsState = requestsState,
                            isBusy = isBusy,
                            onRedeemVoucher = viewModel::redeemVoucher,
                            onSubmitRecharge = viewModel::submitRecharge
                        )
                    }
                    composable("history") {
                        HistoryScreen(logsState = logsState)
                    }
                    composable("provider") {
                        if (showProviderTab) {
                            ProviderConsoleScreen(
                                offersState = offersState,
                                numbersState = numbersState,
                                requestsState = requestsState,
                                vouchersState = vouchersState,
                                usersState = adminUsersState,
                                configState = configState,
                                isBusy = isBusy,
                                onSaveOffer = viewModel::saveOffer,
                                onToggleOffer = viewModel::toggleOffer,
                                onDeleteOffer = viewModel::deleteOffer,
                                onAddCallerNumber = viewModel::addCallerNumber,
                                onToggleCallerNumber = viewModel::toggleCallerNumber,
                                onDeleteCallerNumber = viewModel::deleteCallerNumber,
                                onCreateVoucher = viewModel::createVoucher,
                                onApproveRequest = viewModel::approveRequest,
                                onRejectRequest = viewModel::rejectRequest,
                                onCreditUser = viewModel::creditUser,
                                onSaveConfig = viewModel::saveProviderConfig
                            )
                        }
                    }
                }
            }
        }
    }
}
