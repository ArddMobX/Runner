# Add project specific ProGuard rules here.
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# Room entities, DAOs and database implementations
-keep class com.runner.app.data.db.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# Android services and accessibility/voice components referenced from manifest
-keep class com.runner.app.service.** { *; }
-keep class com.runner.app.MainActivity { *; }
-keep class com.runner.app.ui.OverlayActivity { *; }

# OkHttp / Okio optional JVM/platform dependencies
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# PDFBox Android / Zip4j / Jsoup
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.apache.commons.logging.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-keep class net.lingala.zip4j.** { *; }
-dontwarn org.jsoup.**
