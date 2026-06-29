package com.example.mistyapp2.ui

import com.example.mistyapp2.ui.screens.*
import com.example.mistyapp2.ui.viewmodel.MistyViewModel

// Pattern: Observer — osserva MistyViewModel tramite StateFlow per aggiornare l'UI Compose

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlin.math.roundToInt

class ControlActivity : ComponentActivity() {

    companion object {
        const val EXTRA_IP      = "extra_ip"
        const val EXTRA_NETWORK = "extra_network"
    }

    private lateinit var controlViewModel: MistyViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ip      = intent.getStringExtra(EXTRA_IP)      ?: ""
        val network = intent.getStringExtra(EXTRA_NETWORK) ?: ""

        controlViewModel = ViewModelProvider(this)[MistyViewModel::class.java]

        setContent {
            val vm: MistyViewModel = viewModel()
            LaunchedEffect(ip) { vm.setIpAddress(ip) }
            MaterialTheme {
                ControlRoot(ip = ip, network = network, viewModel = vm)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        controlViewModel.onEnterBackground()
    }

    override fun onStart() {
        super.onStart()
        controlViewModel.onEnterForeground()
    }
}

// ---------------------------------------------------------------------------
// Root: Scaffold con TopBar, BottomNav, Snackbar + overlay Options
// ---------------------------------------------------------------------------

@Composable
private fun ControlRoot(ip: String, network: String, viewModel: MistyViewModel) {
    val navController     = rememberNavController()
    var showOptions       by remember { mutableStateOf(false) }
    val context           = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val commandError      by viewModel.commandError.collectAsState()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute   = backStackEntry?.destination?.route

    // Mostra gli errori REST/stream come Snackbar temporanea.
    // Resetta commandError dopo la visualizzazione per non mostrare lo stesso errore di nuovo.
    LaunchedEffect(commandError) {
        val error = commandError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message = error, duration = SnackbarDuration.Short)
        viewModel.clearCommandError()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier     = Modifier.fillMaxSize(),
            topBar       = {
                TopBar(
                    ip        = ip,
                    isHome    = currentRoute == "home",
                    onHome    = { navController.popBackStack("home", inclusive = false) },
                    onOptions = { showOptions = true }
                )
            },
            bottomBar    = { MistyBottomNavBar(navController, currentRoute) },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            NavHost(
                navController    = navController,
                startDestination = "home",
                modifier         = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                composable("home")    { HomeScreen() }
                composable("drive")   { DriveScreen(viewModel) }
                composable("actions") { ActionsScreen(viewModel) }
                composable("skills")  { SkillsScreen(viewModel) }
                composable("other")   { OtherScreen(viewModel) }
            }
        }

        // Options overlay: fuori dal Scaffold per coprire l'intera schermata incluse le barre
        AnimatedVisibility(
            visible = showOptions,
            enter   = fadeIn() + slideInVertically { it / 8 },
            exit    = fadeOut() + slideOutVertically { it / 8 }
        ) {
            OptionsOverlay(
                ip               = ip,
                network          = network,
                viewModel        = viewModel,
                onDismiss        = { showOptions = false },
                onDisconnectWifi = {
                    showOptions = false
                    viewModel.disconnectFromWifi(network)
                    viewModel.showWifiSetup()
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(MainActivity.EXTRA_SHOW_WIFI, true)
                    )
                    (context as? ComponentActivity)?.finish()
                },
                onSwitchMisty = {
                    showOptions = false
                    viewModel.disconnect()
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(MainActivity.EXTRA_RESET, true)
                    )
                    (context as? ComponentActivity)?.finish()
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Top bar adattiva: IP su Home, pulsante â† su schermate secondarie
// ---------------------------------------------------------------------------

@Composable
private fun TopBar(
    ip       : String,
    isHome   : Boolean,
    onHome   : () -> Unit,
    onOptions: () -> Unit
) {
    Surface(
        color    = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier          = Modifier
                .fillMaxWidth()
                .padding(start = if (isHome) 20.dp else 4.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isHome) {
                Text(
                    text       = ip,
                    fontSize   = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color      = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier   = Modifier.weight(1f)
                )
            } else {
                IconButton(onClick = onHome) {
                    Icon(
                        imageVector        = Icons.Default.Home,
                        contentDescription = "Home",
                        tint               = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier           = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            }
            IconButton(onClick = onOptions) {
                Icon(
                    imageVector        = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint               = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier           = Modifier.size(24.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Options overlay
// ---------------------------------------------------------------------------

@Composable
private fun OptionsOverlay(
    ip              : String,
    network         : String,
    viewModel       : MistyViewModel,
    onDismiss       : () -> Unit,
    onDisconnectWifi: () -> Unit,
    onSwitchMisty   : () -> Unit
) {
    val systemState by viewModel.systemState.collectAsState()
    LaunchedEffect(Unit) {
        viewModel.loadBattery()
        viewModel.loadDeviceInfo()
    }

    val batteryPct   = (systemState.batteryLevel * 100).roundToInt()
    val batteryColor = when {
        systemState.batteryLevel < 0.2f -> MaterialTheme.colorScheme.error
        systemState.batteryLevel < 0.5f -> Color(0xFFF57F17)
        else                            -> Color(0xFF2E7D32)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Spacer(modifier = Modifier.fillMaxWidth().height(56.dp))

            Surface(
                modifier       = Modifier.fillMaxWidth(),
                shape          = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color          = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.padding(24.dp)) {

                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        Text(text = "Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text     = "Robot Info",
                        style    = MaterialTheme.typography.labelLarge,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    OptionsInfoCard(icon = Icons.Default.Wifi,        label = "Network",       value = network.ifBlank { "—" })
                    Spacer(modifier = Modifier.height(6.dp))
                    OptionsInfoCard(icon = Icons.Default.Info,        label = "Serial Number", value = systemState.serialNumber.ifBlank { "—" })
                    Spacer(modifier = Modifier.height(6.dp))
                    OptionsInfoCard(icon = Icons.Default.Settings,    label = "Robot Version", value = systemState.robotVersion.ifBlank { "—" })
                    Spacer(modifier = Modifier.height(6.dp))
                    OptionsInfoCard(
                        icon  = Icons.Default.BatteryFull,
                        label = "Battery",
                        value = "$batteryPct%",
                        extra = {
                            LinearProgressIndicator(
                                progress   = { systemState.batteryLevel },
                                modifier   = Modifier.fillMaxWidth().height(6.dp).padding(top = 4.dp),
                                color      = batteryColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Text(
                        text     = "Actions",
                        style    = MaterialTheme.typography.labelLarge,
                        color    = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    OptionsActionRow(
                        icon        = Icons.Default.WifiOff,
                        title       = "Disconnect Misty from Wi-Fi",
                        subtitle    = "Forget \"$network\" and pick a new network",
                        buttonLabel = "Disconnect",
                        buttonColor = MaterialTheme.colorScheme.errorContainer,
                        textColor   = MaterialTheme.colorScheme.onErrorContainer,
                        onClick     = onDisconnectWifi
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OptionsActionRow(
                        icon        = Icons.Default.LinkOff,
                        title       = "Connect to a new Misty",
                        subtitle    = "Return to the Bluetooth scan screen",
                        buttonLabel = "Switch",
                        buttonColor = MaterialTheme.colorScheme.secondaryContainer,
                        textColor   = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick     = onSwitchMisty
                    )

                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Componenti Options
// ---------------------------------------------------------------------------

@Composable
private fun OptionsInfoCard(
    icon  : ImageVector,
    label : String,
    value : String,
    extra : (@Composable () -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier          = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                extra?.invoke()
            }
        }
    }
}

@Composable
private fun OptionsActionRow(
    icon        : ImageVector,
    title       : String,
    subtitle    : String,
    buttonLabel : String,
    buttonColor : Color,
    textColor   : Color,
    onClick     : () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier          = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onClick,
                colors  = ButtonDefaults.buttonColors(containerColor = buttonColor, contentColor = textColor)
            ) { Text(buttonLabel, style = MaterialTheme.typography.labelMedium) }
        }
    }
}

// ---------------------------------------------------------------------------
// Bottom navigation: Drive | Actions | Skills | Other  (Home non è nel nav)
// ---------------------------------------------------------------------------

private data class BottomNavItem(val route: String, val label: String, val icon: ImageVector)

private val bottomNavItems = listOf(
    BottomNavItem("drive",   "Drive",   Icons.Default.SportsEsports),
    BottomNavItem("actions", "Actions", Icons.Default.Tune),
    BottomNavItem("skills",  "Skills",  Icons.Default.PlayArrow),
    BottomNavItem("other",   "Other",   Icons.Default.MoreHoriz)
)

@Composable
private fun MistyBottomNavBar(navController: NavController, currentRoute: String?) {
    NavigationBar {
        bottomNavItems.forEach { item ->
            NavigationBarItem(
                icon     = { Icon(item.icon, contentDescription = item.label) },
                label    = { Text(item.label) },
                selected = currentRoute == item.route,
                onClick  = {
                    navController.navigate(item.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState    = true
                    }
                }
            )
        }
    }
}
