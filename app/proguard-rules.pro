# Keep source file names and line numbers for production crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Linphone native SDK & JNI callbacks
-keep class org.linphone.core.** { *; }
-dontwarn org.linphone.core.**
-keep class org.linphone.mediastream.** { *; }
-dontwarn org.linphone.mediastream.**

# Moshi reflection / Kotlin codegen models
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }

# Google Play Billing
-keep class com.android.billingclient.api.** { *; }

# Firebase Messaging & App Services
-keepclassmembers class * extends com.google.firebase.messaging.FirebaseMessagingService {
    <init>();
}

# Android Telecom self-managed ConnectionService
-keep class com.example.voip.AeroSipConnectionService { *; }
-keep class com.example.voip.AeroSipConnection { *; }

# Room entities & data models
-keep class com.example.data.** { *; }

# OkHttp / Okio optional runtime platform adapters
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
