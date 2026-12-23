# Keep source file and line numbers for Crashlytics & diagnostic stack traces
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Preserve AndroidX Keep annotation
-keep @androidx.annotation.Keep class * { *; }

# Preserve Firestore POJOs & serialization models (no-arg constructors, fields, @PropertyName)
-keep class com.example.data.model.** { *; }
-keepclassmembers class com.example.data.model.** {
    <init>(...);
    <fields>;
    <methods>;
}
-keep class com.example.data.backup.** { *; }
-keepclassmembers class com.example.data.backup.** { *; }

# Preserve Firebase Services, AppCheck, & WorkManager Workers
-keep class com.example.data.notifications.WesalMessagingService { *; }
-keep class com.example.data.work.** { *; }

# Preserve WebRTC (io.getstream:stream-webrtc-android) JNI & signaling callbacks
-keep class com.example.data.webrtc.** { *; }
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Preserve Firebase AI Logic, App Check, & AI repository models
-keep class com.example.data.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.firebase.ai.** { *; }

# Preserve Lottie dynamic property keypaths
-keep class com.airbnb.lottie.** { *; }

# Preserve Haze & Telephoto & Biometric
-keep class dev.chrisbanes.haze.** { *; }
-keep class me.saket.telephoto.** { *; }
-keep class androidx.biometric.** { *; }

# Preserve Jetpack Credential Manager & Google Identity Services reflective providers in release builds
-keep class androidx.credentials.** { *; }
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Preserve OkHttp & Conscrypt / Android platform warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
