# Mass Print R8 / ProGuard rules
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve Compose state & enum reflection where needed
-keepclassmembers class * extends java.lang.Enum {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep AndroidX SplashScreen & Window insets reflective internals if referenced
-keep class androidx.core.splashscreen.** { *; }
