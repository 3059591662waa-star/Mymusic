# Keep annotations, Room entities/DAOs, and app data/DSP models for R8 release shrinking
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keep class com.example.data.** { *; }
-keep class com.example.dsf.** { *; }
-keep class com.example.update.** { *; }
-keepclassmembers class * {
    @androidx.room.* <methods>;
}

# OkHttp / Okio optional platform warnings
-dontwarn okio.**
-dontwarn okhttp3.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
