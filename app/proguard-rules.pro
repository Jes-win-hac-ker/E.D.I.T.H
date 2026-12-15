# Preserve WebView @JavascriptInterface bridges (e.g. GlobeJsBridge)
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Preserve Shizuku AIDL user-service implementations & Binder interfaces
-keep class com.nexwork.edith.data.ShizukuControlService { *; }
-keep class com.nexwork.edith.data.ShizukuMonetService { *; }
-keep class com.nexwork.edith.data.ShizukuInstallService { *; }
-keep class * implements android.os.IInterface { *; }
-keep class rikka.shizuku.** { *; }

# Preserve kotlinx.serialization generated serializers
-keepattributes Signature, InnerClasses, EnclosingMethod
-keep,includedescriptorclasses class com.nexwork.edith.**$$serializer { *; }
-keepclassmembers class com.nexwork.edith.** {
    *** Companion;
}
-keepclasseswithmembers class com.nexwork.edith.** {
    kotlinx.serialization.KSerializer serializer(...);
}
