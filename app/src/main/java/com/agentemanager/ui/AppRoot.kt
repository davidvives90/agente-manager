package com.agentemanager.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.agentemanager.GameViewModel
import com.agentemanager.Screen
import com.agentemanager.core.model.Country
import com.agentemanager.ui.dashboard.DashboardScreen
import com.agentemanager.ui.events.AgencyScreen
import com.agentemanager.ui.negotiation.NegotiationScreen
import com.agentemanager.ui.players.ClientsScreen
import com.agentemanager.ui.players.MarketScreen
import com.agentemanager.ui.players.PlayerDetailScreen
import com.agentemanager.ui.theme.Palette

private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Screen.Dashboard, "Inicio", Icons.Filled.Home),
    Tab(Screen.Clients, "Clientes", Icons.Filled.Person),
    Tab(Screen.Market, "Mercado", Icons.Filled.Search),
    Tab(Screen.Agency, "Agencia", Icons.Filled.Star),
)

@Composable
fun AppRoot(vm: GameViewModel) {
    val hasGame by vm.hasGame.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    when (hasGame) {
        null -> Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Palette.Emerald)
        }
        false -> NewGameScreen(vm, snackbar)
        true -> GameShell(vm, snackbar)
    }
}

@Composable
private fun GameShell(vm: GameViewModel, snackbar: SnackbarHostState) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    BackHandler(enabled = screen !is Screen.Dashboard) { if (!vm.back()) vm.navigateRoot(Screen.Dashboard) }
    val isRoot = tabs.any { it.screen == screen }

    Scaffold(
        containerColor = Palette.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (isRoot) NavigationBar(containerColor = Palette.Surface) {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = screen == tab.screen,
                        onClick = { vm.navigateRoot(tab.screen) },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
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
                Screen.Dashboard -> DashboardScreen(vm)
                Screen.Clients -> ClientsScreen(vm)
                Screen.Market -> MarketScreen(vm)
                Screen.Agency -> AgencyScreen(vm)
                is Screen.PlayerDetail -> PlayerDetailScreen(vm, s.playerId)
                is Screen.Negotiation -> NegotiationScreen(vm, s.negotiationId)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter), color = Palette.Emerald)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewGameScreen(vm: GameViewModel, snackbar: SnackbarHostState) {
    var agent by remember { mutableStateOf("") }
    var agency by remember { mutableStateOf("") }
    var country by remember { mutableStateOf(Country.SPAIN) }
    val busy by vm.busy.collectAsStateWithLifecycle()

    Scaffold(containerColor = Palette.Background, snackbarHost = { SnackbarHost(snackbar) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text("AGENTE MANAGER", style = MaterialTheme.typography.labelSmall, color = Palette.Emerald)
            Text("Empiezas con un despacho minúsculo y tres juveniles de regional. El resto depende de ti.", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(agent, { agent = it }, label = { Text("Tu nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(agency, { agency = it }, label = { Text("Nombre de la agencia") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("País de origen", style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Country.entries.forEach { c ->
                    FilterChip(selected = c == country, onClick = { country = c }, label = { Text(c.display) })
                }
            }
            Button(
                onClick = { vm.newGame(agent, agency, country) }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (busy) "Generando 5 países, 20 ligas y ~7.000 jugadores…" else "Abrir la agencia") }
        }
    }
}
