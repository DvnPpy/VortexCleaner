package com.vortex.cleaner

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.topjohnwu.superuser.Shell
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class VortexCleanerApp : Application(), ImageLoaderFactory {

    companion object {
        const val CLEANER_CHANNEL_ID = "vortex_cleaner_service_channel"
        const val CLEANER_CHANNEL_NAME = "Pemindaian & Pembersihan Vortex"
        const val CLEANER_CHANNEL_DESC = "Menampilkan progres pemindaian penyimpanan, deteksi duplikat, dan pembersihan latar belakang."

        const val UPDATE_CHANNEL_ID = "vortex_update_channel"
        const val UPDATE_CHANNEL_NAME = "Pembaruan Wajib Aplikasi"
        const val UPDATE_CHANNEL_DESC = "Memberi notifikasi saat versi baru VortexCleaner tersedia di GitHub."
    }

    override fun onCreate() {
        super.onCreate()
        initLibsuShell()
        createNotificationChannels()
    }

    private fun initLibsuShell() {
        runCatching {
            Shell.enableVerboseLogging = BuildConfig.DEBUG
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_MOUNT_MASTER)
                    .setTimeout(15)
            )
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val cleanerChannel = NotificationChannel(
                CLEANER_CHANNEL_ID,
                CLEANER_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = CLEANER_CHANNEL_DESC
                setShowBadge(false)
            }
            manager.createNotificationChannel(cleanerChannel)

            val updateChannel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                UPDATE_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = UPDATE_CHANNEL_DESC
                setShowBadge(true)
            }
            manager.createNotificationChannel(updateChannel)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("vortex_coil_cache"))
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .crossfade(true)
            .respectCacheHeaders(false)
            .build()
    }
}
