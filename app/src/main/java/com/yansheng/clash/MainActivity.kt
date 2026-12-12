package com.yansheng.clash

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.yansheng.clash.ui.WatchMetaViewModel
import com.yansheng.clash.ui.screens.AboutDisclaimerScreen
import com.yansheng.clash.ui.screens.FileBrowserScreen
import com.yansheng.clash.ui.screens.HomeScreen
import com.yansheng.clash.ui.screens.ModeScreen
import com.yansheng.clash.ui.screens.MonitorScreen
import com.yansheng.clash.ui.screens.ProfilesScreen
import com.yansheng.clash.ui.screens.ProxiesScreen
import com.yansheng.clash.ui.screens.RulesScreen
import com.yansheng.clash.ui.screens.SettingsScreen
import com.yansheng.clash.ui.theme.WatchMetaTheme

class MainActivity : ComponentActivity() {

    private val viewModel: WatchMetaViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 通知权限结果无需阻断使用 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            WatchMetaTheme {
                val toast by viewModel.toastMessage.collectAsState()
                val settings by viewModel.settings.collectAsState()

                LaunchedEffect(toast) {
                    if (!toast.isNullOrBlank()) {
                        Toast.makeText(this@MainActivity, toast, Toast.LENGTH_SHORT).show()
                        viewModel.clearToast()
                    }
                }

                AppScaffold {
                    if (!settings.disclaimerAccepted) {
                        AboutDisclaimerScreen(
                            requireAccept = true,
                            onAccept = { viewModel.acceptDisclaimer() }
                        )
                    } else {
                        val navController = rememberSwipeDismissableNavController()
                        SwipeDismissableNavHost(
                            navController = navController,
                            startDestination = ROUTE_HOME
                        ) {
                            composable(ROUTE_HOME) {
                                HomeScreen(
                                    viewModel = viewModel,
                                    onOpenProxies = { navController.navigate(ROUTE_PROXIES) },
                                    onOpenProfiles = { navController.navigate(ROUTE_PROFILES) },
                                    onOpenMode = { navController.navigate(ROUTE_MODE) },
                                    onOpenMonitor = { navController.navigate(ROUTE_MONITOR) },
                                    onOpenSettings = { navController.navigate(ROUTE_SETTINGS) }
                                )
                            }
                            composable(ROUTE_PROXIES) {
                                ProxiesScreen(viewModel = viewModel)
                            }
                            composable(ROUTE_PROFILES) {
                                ProfilesScreen(
                                    viewModel = viewModel,
                                    onOpenFileBrowser = { navController.navigate(ROUTE_FILE_BROWSER) }
                                )
                            }
                            composable(ROUTE_FILE_BROWSER) {
                                FileBrowserScreen(
                                    viewModel = viewModel,
                                    onImportedBack = { navController.popBackStack() }
                                )
                            }
                            composable(ROUTE_MODE) {
                                ModeScreen(
                                    viewModel = viewModel,
                                    onOpenRules = { navController.navigate(ROUTE_RULES) }
                                )
                            }
                            composable(ROUTE_RULES) {
                                RulesScreen(viewModel = viewModel)
                            }
                            composable(ROUTE_MONITOR) {
                                MonitorScreen(viewModel = viewModel)
                            }
                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(
                                    viewModel = viewModel,
                                    onOpenAbout = { navController.navigate(ROUTE_ABOUT) }
                                )
                            }
                            composable(ROUTE_ABOUT) {
                                AboutDisclaimerScreen(requireAccept = false)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshLocalState()
    }

    companion object {
        private const val ROUTE_HOME = "home"
        private const val ROUTE_PROXIES = "proxies"
        private const val ROUTE_PROFILES = "profiles"
        private const val ROUTE_FILE_BROWSER = "file_browser"
        private const val ROUTE_MODE = "mode"
        private const val ROUTE_RULES = "rules"
        private const val ROUTE_MONITOR = "monitor"
        private const val ROUTE_SETTINGS = "settings"
        private const val ROUTE_ABOUT = "about"
    }
}
