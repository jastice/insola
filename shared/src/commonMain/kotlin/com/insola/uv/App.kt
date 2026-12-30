package com.insola.uv

import androidx.compose.runtime.Composable
import com.insola.uv.dashboard.DashboardScreen
import com.insola.uv.dashboard.DashboardViewModel

/**
 * App root. The [viewModel] is built and owned by the platform entrypoint (e.g. `MainActivity`),
 * which supplies the live forecast/location providers via manual DI — that's also where the
 * location-permission launcher lives, so it can call [DashboardViewModel.refresh] on a grant.
 *
 * [devMode] gates the hidden dev affordances (long-press scenario picker); it's typically the
 * platform's debug flag. [onSkyDarkChange] lets the platform match its system-bar icons to the sky.
 * [onUseDeviceLocation] runs when the user switches back to the phone's location, so the platform can
 * ask for permission before calling [DashboardViewModel.useDeviceLocation].
 */
@Composable
fun App(
    viewModel: DashboardViewModel,
    devMode: Boolean = false,
    onSkyDarkChange: (Boolean) -> Unit = {},
    onUseDeviceLocation: () -> Unit = viewModel::useDeviceLocation,
) {
    DashboardScreen(viewModel, devMode, onSkyDarkChange, onUseDeviceLocation)
}
