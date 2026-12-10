package com.vortex.cleaner

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.vortex.cleaner.core.service.CleanerTaskCoordinator
import com.vortex.cleaner.core.update.GitHubUpdateChecker
import com.vortex.cleaner.presentation.navigation.VortexAppScaffold
import com.vortex.cleaner.ui.theme.VortexCleanerTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var taskCoordinator: CleanerTaskCoordinator

    @Inject
    lateinit var gitHubUpdateChecker: GitHubUpdateChecker

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* State refreshed automatically on ON_RESUME */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )

        setContent {
            VortexCleanerTheme {
                VortexAppScaffold(
                    taskCoordinator = taskCoordinator,
                    gitHubUpdateChecker = gitHubUpdateChecker,
                    onOpenAllFilesPermission = ::requestAllFilesAccess,
                    onOpenUsageAccessSettings = ::openUsageAccessSettings,
                    onOpenAppInfoSettings = ::openAppInfoSettings,
                    onRequestNotificationPermission = ::requestNotificationPermission
                )
            }
        }
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            val launched = runCatching {
                startActivity(intent)
                true
            }.getOrDefault(false)
            if (!launched) {
                runCatching {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        } else {
            runtimePermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    /**
     * Membuka daftar "Akses data penggunaan" secara langsung (tanpa data package:) agar di HP Samsung One UI
     * & Android 13–15 pengguna bisa mengetuk VortexCleaner untuk memicu dialog "Setelan terbatas",
     * sehingga menu tersembunyi "⋮ -> Izinkan setelan terbatas" muncul di Info Aplikasi.
     */
    private fun openUsageAccessSettings() {
        val listIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            startActivity(listIntent)
            true
        }.getOrDefault(false)
        if (!launched) {
            runCatching {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    /**
     * Membuka halaman Info Aplikasi VortexCleaner agar pengguna dapat mengetuk menu ⋮ (titik tiga kanan atas)
     * lalu memilih "Izinkan setelan terbatas" pada Samsung One UI / Android 13+.
     */
    private fun openAppInfoSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runtimePermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }
}
