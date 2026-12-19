# Mass Print R8 / ProGuard rules (v1.0.0)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve enum reflection used by JSON settings/history/config deserialization
-keepclassmembers class * extends java.lang.Enum {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Preserve AndroidX SplashScreen internals
-keep class androidx.core.splashscreen.** { *; }

# Preserve CameraX Camera2 provider instantiated via manifest metadata/reflection
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider { *; }

# Preserve shared android-core crash recovery entry points
-keep class com.massbim.core.common.crash.** { *; }

# Strip verbose/debug/info logs in release APK while keeping warnings & errors for diagnostics
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
