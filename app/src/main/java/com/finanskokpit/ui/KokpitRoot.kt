@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.finanskokpit.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.activity.compose.BackHandler
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import com.finanskokpit.ui.components.LocalCompact
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finanskokpit.notification.Notifications
import com.finanskokpit.ui.screens.CalendarScreen
import com.finanskokpit.ui.screens.CashScreen
import com.finanskokpit.ui.screens.CockpitScreen
import com.finanskokpit.ui.screens.AnalysisScreen
import com.finanskokpit.ui.screens.MoreScreen
import com.finanskokpit.ui.screens.DailyScreen
import com.finanskokpit.ui.screens.ReportsScreen
import com.finanskokpit.ui.screens.SettingsScreen
import com.finanskokpit.ui.theme.K
import kotlinx.coroutines.launch

private fun Screen.icon(): ImageVector = when (this) {
    Screen.COCKPIT -> Icons.Outlined.Dashboard
    Screen.DAILY -> Icons.Outlined.AddCircleOutline
    Screen.CALENDAR -> Icons.Outlined.CalendarMonth
    Screen.MORE -> Icons.Outlined.Menu
    Screen.CASH -> Icons.Outlined.AccountBalanceWallet
    Screen.ANALYSIS -> Icons.Outlined.Insights
    Screen.REPORTS -> Icons.Outlined.Assessment
    Screen.SETTINGS -> Icons.Outlined.Settings
}

@Composable
fun KokpitRoot(vm: MainViewModel) {
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val screen by vm.screen.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var errorFlag by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.events.collect { ev ->
            when (ev) {
                is UiEvent.Message -> scope.launch {
                    errorFlag = false
                    snackbar.currentSnackbarData?.dismiss()
                    val r = snackbar.showSnackbar(
                        message = ev.text,
                        actionLabel = if (ev.undoGroupId != null) "GERİ AL" else null,
                        duration = if (ev.undoGroupId != null) SnackbarDuration.Long else SnackbarDuration.Short,
                    )
                    if (r == SnackbarResult.ActionPerformed && ev.undoGroupId != null) vm.undo(ev.undoGroupId)
                }
                is UiEvent.Error -> scope.launch {
                    errorFlag = true
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(ev.text, duration = SnackbarDuration.Long, withDismissAction = true)
                }
            }
        }
    }

    // Bildirim izni: hatırlatma açıkken ve vadeli kayıt varken bir kez istenir
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val hasDue = ledger?.expenses?.any { it.remaining > 0 } == true
    val reminderOn = ledger?.settings?.reminderEnabled == true
    LaunchedEffect(hasDue, reminderOn) {
        if (Build.VERSION.SDK_INT >= 33 && hasDue && reminderOn && !Notifications.hasPermission(context)) {
            val prefs = Notifications.prefs(context)
            if (!prefs.getBoolean(Notifications.KEY_PERMISSION_ASKED, false)) {
                prefs.edit().putBoolean(Notifications.KEY_PERMISSION_ASKED, true).apply()
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val compact = LocalConfiguration.current.screenWidthDp < 600
    CompositionLocalProvider(LocalCompact provides compact) {
    Scaffold(
        containerColor = K.Canvas,
        bottomBar = {
            if (compact) {
                NavigationBar(containerColor = K.Surface, tonalElevation = 0.dp) {
                    Screen.TABS.forEach { s ->
                        NavigationBarItem(
                            selected = s == screen.tab,
                            onClick = { vm.navigate(s) },
                            icon = { Icon(s.icon(), contentDescription = s.label) },
                            label = { Text(s.label, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = K.Indigo,
                                selectedTextColor = K.Indigo,
                                indicatorColor = K.tint(K.Indigo),
                                unselectedIconColor = K.Muted,
                                unselectedTextColor = K.Muted,
                            ),
                        )
                    }
                }
            }
        },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = K.Raised,
                    contentColor = if (errorFlag) K.Red else K.Text,
                    actionColor = K.Indigo,
                    dismissActionContentColor = K.Muted,
                )
            }
        },
    ) { padding ->
        Row(
            Modifier
                .fillMaxSize()
                .background(K.Canvas)
                .padding(padding),
        ) {
            if (!compact) NavigationRail(
                modifier = Modifier.width(88.dp),
                containerColor = K.Surface,
                header = {
                    Spacer(Modifier.height(8.dp))
                    Text("₺", style = MaterialTheme.typography.headlineSmall, color = K.Indigo)
                    Spacer(Modifier.height(16.dp))
                },
            ) {
                Screen.TABS.forEach { s ->
                    NavigationRailItem(
                        selected = s == screen.tab,
                        onClick = { vm.navigate(s) },
                        icon = { Icon(s.icon(), contentDescription = s.label) },
                        label = { Text(s.label) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = K.Indigo,
                            selectedTextColor = K.Indigo,
                            indicatorColor = K.tint(K.Indigo),
                            unselectedIconColor = K.Muted,
                            unselectedTextColor = K.Muted,
                        ),
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }
            Box(Modifier.fillMaxSize()) {
                val l = ledger
                if (l == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = K.Indigo)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        if (status.readOnly) {
                            ReadOnlyBanner(onFix = { vm.navigate(Screen.SETTINGS) })
                        }
                        if (screen in Screen.SUB) {
                            BackHandler { vm.navigate(Screen.MORE) }
                            Row(
                                Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = { vm.navigate(Screen.MORE) }) {
                                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Geri", tint = K.Text)
                                }
                                Text("Daha fazla", color = K.Muted, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        when (screen) {
                            Screen.COCKPIT -> CockpitScreen(vm, l)
                            Screen.DAILY -> DailyScreen(vm, l)
                            Screen.CALENDAR -> CalendarScreen(vm, l)
                            Screen.MORE -> MoreScreen(vm)
                            Screen.CASH -> CashScreen(vm, l)
                            Screen.ANALYSIS -> AnalysisScreen(vm, l)
                            Screen.REPORTS -> ReportsScreen(vm, l)
                            Screen.SETTINGS -> SettingsScreen(vm, l)
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ReadOnlyBanner(onFix: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(K.tint(K.Red))
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Salt okunur mod: bir veri dosyası okunamadı. Verileriniz korunuyor; düzeltmek için Veri Sağlığı'na gidin.",
            color = K.Red, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onFix) { Text("Düzelt") }
    }
}
