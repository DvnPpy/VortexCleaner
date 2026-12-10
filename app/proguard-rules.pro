# ==============================================================================
# VortexCleaner ProGuard / R8 Rules
# ==============================================================================

-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*, SourceFile, LineNumberTable

# --- Room Database, Entities, DAOs, TypeConverters ---
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.vortex.cleaner.data.local.** { *; }

# --- Dagger Hilt ---
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keep @dagger.hilt.android.HiltAndroidApp class * { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keepclassmembers class * {
    @javax.inject.Inject <init>(...);
}

# --- Shizuku IPC (Keep reflection targets including Shizuku.newProcess) ---
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keepclassmembers class rikka.shizuku.Shizuku {
    *** newProcess(...);
    public static *;
    private static *;
}
-keep class * extends android.os.IInterface { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# --- Libsu (Root UID 0 Shell & I/O) ---
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# --- Coil Image & Video Decoder ---
-keep class coil.** { *; }
-dontwarn coil.**

# --- Kotlin Coroutines ---
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# --- ExifInterface ---
-keep class androidx.exifinterface.** { *; }

# --- VortexCleaner Models & Enum Preservation ---
-keep class com.vortex.cleaner.domain.model.** { *; }
-keep class com.vortex.cleaner.core.shell.** { *; }
-keep class com.vortex.cleaner.core.scanner.** { *; }
-keep class com.vortex.cleaner.core.update.** { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
