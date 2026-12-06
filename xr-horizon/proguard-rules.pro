-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable

# JNI names are bound from native code and must remain stable.
-keep class hev.htp.** { *; }
-keep class myssh.** { *; }

# Remove verbose Android logging from optimized release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}

# WorkManager / Room reflection under AGP 9 R8 full mode.
-keep class androidx.work.impl.WorkDatabase_Impl {
    public <init>();
}
