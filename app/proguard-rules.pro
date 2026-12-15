# Muse Nexus ProGuard/R8 rules (Sprint 4 hardening)

# Room entities & generated code
-keep class com.zephyrgraphic.musenexus.data.local.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase { *; }

# Keep Hilt/Dagger generated factories usable
-dontwarn dagger.**
-dontwarn javax.inject.**

# WebView JavaScript bridges & profile APIs
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.zephyrgraphic.musenexus.engine.** { *; }
-keep class com.zephyrgraphic.musenexus.protocol.** { *; }
-keep class com.zephyrgraphic.musenexus.proxy.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# Compose runtime basics are handled by the default Android rules +
# Compose compiler; keep app composables' state holders
-keep class com.zephyrgraphic.musenexus.ui.** { *; }

# Biometric
-dontwarn androidx.biometric.**

# Line numbers for crash readability
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
