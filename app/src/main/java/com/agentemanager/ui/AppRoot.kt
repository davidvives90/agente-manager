package com.agentemanager.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.Menu
import com.agentemanager.Screen
import com.agentemanager.Tab
import com.agentemanager.core.engine.Achievement
import com.agentemanager.ui.dashboard.DashboardScreen
import com.agentemanager.ui.inbox.InboxScreen
import com.agentemanager.ui.market.MarketScreen
import com.agentemanager.ui.menu.AgentCreatorScreen
import com.agentemanager.ui.menu.SlotsScreen
import com.agentemanager.ui.negotiation.NegotiationScreen
import com.agentemanager.ui.players.ClientsScreen
import com.agentemanager.ui.players.PlayerDetailScreen
import com.agentemanager.ui.theme.Palette
import com.agentemanager.ui.world.WorldScreen
import kotlinx.coroutines.delay

private fun Tab.icon(): ImageVector = when (this) {
    Tab.OFFICE -> Icons.Filled.Home
    Tab.CLIENTS -> Icons.Filled.Person
    Tab.MARKET -> Icons.Filled.Search
    Tab.INBOX -> Icons.Filled.Email
    Tab.WORLD -> Icons.Filled.Place
}

@Composable
fun AppRoot(vm: GameViewModel) {
    val repo by vm.repo.collectAsStateWithLifecycle()
    val menu by vm.menu.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // Banner global de logros (se dispara desde cualquier pantalla)
    var banner by remember { mutableStateOf<Achievement?>(null) }
    LaunchedEffect(Unit) { vm.toasts.collect { banner = it; delay(3500); banner = null } }

    Box(Modifier.fillMaxSize().background(Palette.Background)) {
        if (repo == null) {
            when (val m = menu) {
                Menu.Slots -> SlotsScreen(vm, snackbar)
                is Menu.Creator -> AgentCreatorScreen(vm, m.slot, snackbar)
            }
        } else GameShell(vm, snackbar)

        AnimatedVisibility(
            visible = banner != null,
            enter = slideInVertically { -it }, exit = slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
        ) {
            banner?.let { a ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.SurfaceHigh)
                        .border(1.dp, Palette.Amber, RoundedCornerShape(14.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("🏆", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("LOGRO DESBLOQUEADO", style = MaterialTheme.typography.labelSmall, color = Palette.Amber)
                        Text(a.title, style = MaterialTheme.typography.titleMedium)
                        Text(a.description, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
                    }
                }
            }
        }
    }
}

@Composable
private fun GameShell(vm: GameViewModel, snackbar: SnackbarHostState) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val negotiations by vm.negotiations.collectAsStateWithLifecycle()
    val clients by vm.clients.collectAsStateWithLifecycle()
    val isRoot = screen is Screen.Main
    BackHandler(enabled = !isRoot || (screen as? Screen.Main)?.tab != Tab.OFFICE) {
        if (!vm.back()) vm.tab(Tab.OFFICE)
    }

    Scaffold(
        containerColor = Palette.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (isRoot) NavigationBar(containerColor = Palette.Surface) {
                Tab.entries.forEach { tab ->
                    val badge = when (tab) {
                        Tab.INBOX -> events.size + negotiations.count { it.readyToSign || it.status.name == "PLAYER_DECISION" }
                        Tab.CLIENTS -> clients.count { it.clubId == null || it.form < 35 || it.agentSatisfaction < 40 || it.injuredWeeks > 0 || (it.contractYearsLeft <= 1 && it.preContractClubId == null) }
                        else -> 0
                    }
                    NavigationBarItem(
                        selected = (screen as? Screen.Main)?.tab == tab,
                        onClick = { vm.tab(tab) },
                        icon = {
                            BadgedBox(badge = { if (badge > 0) Badge(containerColor = Palette.Amber) { Text("$badge") } }) {
                                Icon(tab.icon(), contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.Emerald, selectedTextColor = Palette.Emerald,
                            indicatorColor = Palette.EmeraldDark.copy(alpha = 0.4f),
                            unselectedIconColor = Palette.TextMuted, unselectedTextColor = Palette.TextMuted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = screen) {
                is Screen.Main -> when (s.tab) {
                    Tab.OFFICE -> DashboardScreen(vm)
                    Tab.CLIENTS -> ClientsScreen(vm)
                    Tab.MARKET -> MarketScreen(vm)
                    Tab.INBOX -> InboxScreen(vm)
                    Tab.WORLD -> WorldScreen(vm)
                }
                is Screen.PlayerDetail -> PlayerDetailScreen(vm, s.playerId)
                is Screen.Negotiation -> NegotiationScreen(vm, s.negotiationId)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter), color = Palette.Emerald)
        }
    }
}
