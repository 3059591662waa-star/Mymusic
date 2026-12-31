# Keep annotations, Room entities/DAOs, and WebView JS bridge for R8 release shrinking
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,JavascriptInterface

-keep @androidx.room.Entity class * {
    <init>(...);
}
-keepclassmembers class * {
    @androidx.room.* <methods>;
}

# Keep WebView JS bridge methods for Apple Music playback progress/state callbacks
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.example.player.AppleMusicWebPlayer$JsBridge { *; }

# OkHttp / Okio optional platform warnings
-dontwarn okio.**
-dontwarn okhttp3.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**

# Strip verbose/debug log calls in release builds to reduce DEX size
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

