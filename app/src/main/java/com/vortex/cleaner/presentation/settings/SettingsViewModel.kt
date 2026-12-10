package com.vortex.cleaner.presentation.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vortex.cleaner.core.update.GitHubUpdateChecker
import com.vortex.cleaner.core.update.UpdateCheckResult
import com.vortex.cleaner.data.local.entity.FileEntity
import com.vortex.cleaner.data.local.entity.PrivilegeMode
import com.vortex.cleaner.data.local.entity.ScanSummary
import com.vortex.cleaner.data.local.entity.WhitelistedFolderEntity
import com.vortex.cleaner.domain.repository.StorageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val privilegeMode: PrivilegeMode = PrivilegeMode.STANDARD,
    val isRootGranted: Boolean = false,
    val shizukuBinderReady: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val allFilesAccessGranted: Boolean = false,
    val usageAccessGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val isCheckingUpdate: Boolean = false,
    val whitelistedFolders: List<WhitelistedFolderEntity> = emptyList(),
    val whitelistedFiles: List<FileEntity> = emptyList(),
    val scanHistory: List<ScanSummary> = emptyList()
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val storageRepository: StorageRepository,
    private val gitHubUpdateChecker: GitHubUpdateChecker
) : ViewModel() {

    private val permissionSnapshot = MutableStateFlow(readPermissionSnapshot())

    private val privilegeStateFlow = combine(
        storageRepository.privilegeMode,
        storageRepository.shizukuBinderReady,
        storageRepository.shizukuPermissionGranted,
        permissionSnapshot
    ) { mode, binderReady, shizukuGranted, perms ->
        PrivilegeBundle(
            mode = mode,
            rootGranted = perms.rootGranted || mode == PrivilegeMode.ROOT,
            shizukuBinderReady = binderReady,
            shizukuGranted = shizukuGranted,
            allFilesGranted = perms.allFilesGranted,
            usageAccessGranted = perms.usageAccessGranted,
            notificationsGranted = perms.notificationsGranted
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        privilegeStateFlow,
        gitHubUpdateChecker.isChecking,
        storageRepository.observeWhitelistedFolders(),
        storageRepository.observeWhitelistedFiles(),
        storageRepository.observeScanHistory()
    ) { priv, checkingUpdate, whitelistedFolders, whitelist, history ->
        SettingsUiState(
            privilegeMode = priv.mode,
            isRootGranted = priv.rootGranted,
            shizukuBinderReady = priv.shizukuBinderReady,
            shizukuPermissionGranted = priv.shizukuGranted,
            allFilesAccessGranted = priv.allFilesGranted,
            usageAccessGranted = priv.usageAccessGranted,
            notificationsGranted = priv.notificationsGranted,
            isCheckingUpdate = checkingUpdate,
            whitelistedFolders = whitelistedFolders,
            whitelistedFiles = whitelist,
            scanHistory = history
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    init {
        refreshPermissionsAndPrivileges()
    }

    fun refreshPermissionsAndPrivileges() {
        permissionSnapshot.value = readPermissionSnapshot()
        viewModelScope.launch {
            storageRepository.refreshPrivilegeMode()
            permissionSnapshot.value = readPermissionSnapshot()
        }
    }

    fun requestShizukuPermission(): Boolean {
        return storageRepository.requestShizukuPermission()
    }

    fun tryGrantUsageAccessViaShell(onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val granted = storageRepository.tryGrantUsageAccessElevated()
            permissionSnapshot.value = readPermissionSnapshot()
            onResult(granted)
        }
    }

    fun removeFromWhitelist(path: String) {
        viewModelScope.launch {
            storageRepository.toggleWhitelist(path, whitelisted = false)
        }
    }

    fun removeFolderFromWhitelist(folderPath: String) {
        viewModelScope.launch {
            storageRepository.unlockFolderWhitelist(folderPath)
        }
    }

    fun checkGitHubUpdates(onMessage: (String) -> Unit) {
        viewModelScope.launch {
            when (val result = gitHubUpdateChecker.checkForUpdate(notifyIfAvailable = true)) {
                is UpdateCheckResult.UpdateRequired -> {
                    onMessage("Pembaruan wajib tersedia: ${result.release.tagName}")
                }
                is UpdateCheckResult.UpToDate -> {
                    onMessage("VortexCleaner v${result.currentVersion} sudah versi terbaru.")
                }
                is UpdateCheckResult.Failed -> {
                    onMessage("Gagal memeriksa pembaruan: ${result.reason}")
                }
            }
        }
    }

    fun openGitHubRepo(context: Context) {
        gitHubUpdateChecker.openWebUrl(context, GitHubUpdateChecker.REPO_WEB_URL)
    }

    private fun readPermissionSnapshot(): LocalPermissions {
        val notificationsOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return LocalPermissions(
            rootGranted = storageRepository.isRootAvailableCached(),
            allFilesGranted = storageRepository.isAllFilesAccessGranted(),
            usageAccessGranted = storageRepository.hasUsageStatsPermission(),
            notificationsGranted = notificationsOk
        )
    }

    private data class LocalPermissions(
        val rootGranted: Boolean,
        val allFilesGranted: Boolean,
        val usageAccessGranted: Boolean,
        val notificationsGranted: Boolean
    )

    private data class PrivilegeBundle(
        val mode: PrivilegeMode,
        val rootGranted: Boolean,
        val shizukuBinderReady: Boolean,
        val shizukuGranted: Boolean,
        val allFilesGranted: Boolean,
        val usageAccessGranted: Boolean,
        val notificationsGranted: Boolean
    )
}
