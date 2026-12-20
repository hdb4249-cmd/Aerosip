# Aggressive R8 optimization & repackaging
-repackageclasses ''
-allowaccessmodification

# Keep source file names and line numbers for production crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Strip verbose, debug, and info logs from release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Baresip + libre JNI bridge: keep only native method signatures (for RegisterNatives)
# and C-invoked static callbacks so Kotlin helpers remain shrunk/obfuscated.
-keep class com.example.voip.BaresipNativeBridge {
    native <methods>;
    public static void onRegistrationEvent(long, int, java.lang.String);
    public static void onCallEvent(long, long, int, java.lang.String, java.lang.String, boolean, java.lang.String);
    public static void onSipTrace(int, java.lang.String, java.lang.String);
}

# Firebase Messaging & App Services
-keepclassmembers class * extends com.google.firebase.messaging.FirebaseMessagingService {
    <init>();
}

# Android Telecom self-managed ConnectionService entry points
-keep class com.example.voip.AeroSipConnectionService {
    <init>();
}

# OkHttp / Okio optional runtime platform adapters
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
