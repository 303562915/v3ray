# R8 / ProGuard keep rules for v3ray (added for size reduction).
#
# The project ships release with isMinifyEnabled=false. Enabling R8 removes the dead
# weight of the Kotlin stdlib, Compose, OkHttp, Coil, ZXing and CameraX. The rules below
# keep exactly what survives on reflection, JNI, Gson and the framework.

# --- Kotlin coroutines: the internal suspend machinery must keep its names ---
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }

# --- Gson: every persisted / network DTO is (de)serialized reflectively ---
# The whole dto package is kept verbatim. It is small relative to the libraries being
# stripped, and losing a @SerializedName field to obfuscation would corrupt the saved
# MMKV state and the node/subscription JSON — a silent data-loss bug, not a crash.
-keep class com.v2ray.ang.dto.** { *; }
-keepclassmembers class com.v2ray.ang.dto.** { *; }

# --- Gson: private persistent DTOs outside the dto package ---
# MmkvManager.StoredNodeFilterRule is persisted to MMKV as JSON and read back by
# field name. Obfuscating it would make stored rules silently fail to parse on
# upgrade from a non-R8 build, resetting the node filter rules.
-keep class com.v2ray.ang.handler.MmkvManager$StoredNodeFilterRule { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod, Exceptions, Annotation
-keepattributes *Annotation*

# --- Gson internals reach types by reflection ---
-keep class com.google.gson.** { *; }
-keep class sun.misc.Unsafe { *; }
-dontwarn com.google.gson.**

# --- JNI: native methods must not be renamed, the JVM looks them up by exact name ---
-keepclasseswithmembernames class * {
    native <methods>;
}

# --- AIDL-generated service (silent install via Shizuku) ---
-keep class com.v2ray.ang.IUserService** { *; }

# --- Shizuku user service: started by class name, in a process Shizuku creates ---
# Shizuku reads the name from the ComponentName this app hands it and instantiates the class
# reflectively inside `app_process`, so neither the name nor the constructors may be renamed or
# removed. Without this the release build (isMinifyEnabled = true) starts nothing, the bind never
# connects, and every install falls back to the system installer after the 10 s timeout.
-keep class com.v2ray.ang.service.UserService { *; }

# --- MMKV static: native side registers callbacks reflectively ---
-keep class com.tencent.mmkv.** { *; }

# --- Shizuku: service + binder stubs are resolved by class name ---
-keep class dev.rikka.shizuku.** { *; }
-dontwarn dev.rikka.shizuku.**

# --- OkHttp / Okio use reflection for platform codecs ---
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# --- Coil resolves image loaders reflectively ---
-keep class coil3.** { *; }
-dontwarn coil3.**

# --- CameraX / ZXing: keep only the entry points, allow the rest to shrink ---
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# --- Compose: keep the runtime's reflection entry points ---
-keep class androidx.compose.runtime.** { *; }
-dontwarn androidx.compose.runtime.**

# Keep line numbers so a minified crash report still names a file and line.
-keepattributes SourceFile, LineNumberTable
