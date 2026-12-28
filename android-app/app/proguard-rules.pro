# CrimsonFS R8/ProGuard rules (non-debuggable release APK)

# Blood + libarchive JNI bridge
-keep class dev.crimsonfs.core.CrimsonNative { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Shizuku API & future UserService AIDL stubs/interfaces
-keep class rikka.shizuku.** { *; }
-keep class dev.crimsonfs.storage.*Shizuku* { *; }
-keep interface dev.crimsonfs.storage.** { *; }
-dontwarn rikka.shizuku.**

# DataStore preferences & protobuf-lite runtime
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
-keep class androidx.datastore.** { *; }

# Kotlin coroutines service loader / exception handler
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# zip4j (AES-256 ZIP, split ZIP, in-place entry edits)
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**

# jaudiotagger (audio metadata & cover art; LGPL-2.1+)
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# androidx.biometric
-keep class androidx.biometric.** { *; }
-dontwarn androidx.biometric.**
