package com.smartir.remote.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ui.screens.BrandsScreen
import com.smartir.remote.ui.screens.ConfirmScreen
import com.smartir.remote.ui.screens.CustomRemoteScreen
import com.smartir.remote.ui.screens.HistoryScreen
import com.smartir.remote.ui.screens.HomeScreen
import com.smartir.remote.ui.screens.IrTestScreen
import com.smartir.remote.ui.screens.ModelsScreen
import com.smartir.remote.ui.screens.RemoteScreen
import com.smartir.remote.ui.screens.ScanScreen
import com.smartir.remote.ui.screens.SearchScreen
import com.smartir.remote.ui.screens.SettingsScreen

@Composable
fun AppNav(openRemote: Long = -1L, onOpened: () -> Unit = {}) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    val openSaved: (Long) -> Unit = { id -> nav.navigate("remote/$id") { popUpTo("home") } }
    val confirm: (String, String) -> Unit = { cat, pid -> nav.navigate("confirm/$cat/${Uri.encode(pid)}") }
    val scan: (DeviceCategory, String) -> Unit = { cat, brand -> nav.navigate("scan/${cat.name}?brand=${Uri.encode(brand)}") }

    // Opened from a launcher shortcut. popUpTo gives the screen a new view model, so a shortcut for
    // another remote never shows the one that was open before.
    LaunchedEffect(openRemote) {
        if (openRemote > 0) {
            openSaved(openRemote)
            onOpened()
        }
    }
    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onCategory = { nav.navigate("brands/${it.name}") },
                onRemote = { nav.navigate("remote/$it") },
                onSearch = { nav.navigate("search") },
                onCustom = { nav.navigate("custom") },
                onIrTest = { nav.navigate("irtest") },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("brands/{category}") {
            BrandsScreen(
                onBack = back,
                onScanAll = { cat -> scan(cat, "") },
                onBrand = { cat, brand -> nav.navigate("models/${cat.name}/${Uri.encode(brand)}") },
            )
        }
        composable("models/{category}/{brand}") {
            ModelsScreen(onBack = back, onScan = scan, onModel = { cat, pid -> confirm(cat.name, pid) })
        }
        composable(
            "scan/{category}?brand={brand}",
            listOf(navArgument("brand") { type = NavType.StringType; defaultValue = "" }),
        ) { ScanScreen(onBack = back, onConfirm = confirm) }
        composable("search") { SearchScreen(onBack = back, onPick = confirm) }
        composable("custom") { CustomRemoteScreen(onBack = back, onSaved = openSaved) }
        composable("irtest") { IrTestScreen(onBack = back) }
        composable("confirm/{category}/{profileId}") { ConfirmScreen(onBack = back, onSaved = openSaved) }
        composable("remote/{id}", listOf(navArgument("id") { type = NavType.LongType })) { RemoteScreen(onBack = back) }
        composable("settings") { SettingsScreen(onBack = back, onHistory = { nav.navigate("history") }) }
        composable("history") { HistoryScreen(onBack = back) }
    }
}
