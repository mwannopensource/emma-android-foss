# Safe R8 optimization & keep rules for Emma Android (including F-Droid reproducible builds)
# Avoid -repackageclasses '' and -allowaccessmodification which can cause IllegalAccessError
# or reflection failures across Android 14-16 Services, Compose, and Kotlinx Serialization.
-renamesourcefileattribute SourceFile
-keepattributes SourceFile, LineNumberTable, *Annotation*, InnerClasses, Signature, EnclosingMethod

-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# Keep Android manifest components intact
-keep public class * extends android.app.Application
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.inputmethodservice.InputMethodService
-keep public class * extends android.accessibilityservice.AccessibilityService
-keep public class * extends android.service.notification.NotificationListenerService
-keep public class * extends android.service.dreams.DreamService
-keep public class * extends android.service.voice.VoiceInteractionService
-keep public class * extends android.service.voice.VoiceInteractionSessionService
-keep public class * extends android.telecom.InCallService
-keep public class * extends android.telecom.CallScreeningService

# Keep Kotlinx Serialization models, enums, and serializers
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.wannlabs.emma.**$$serializer { *; }
-keepclassmembers class com.wannlabs.emma.** {
    *** Companion;
}
-keepclasseswithmembers class com.wannlabs.emma.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers enum com.wannlabs.emma.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Security Crypto / Tink
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.crypto.**
-dontwarn com.google.crypto.tink.**

# Jetpack XR Projected (Android XR Glasses AIDL & capability bindings)
-keep class androidx.xr.projected.** { *; }
-dontwarn androidx.xr.projected.**
-dontwarn androidx.xr.runtime.**
