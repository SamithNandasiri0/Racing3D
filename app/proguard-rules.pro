# Nitro Apex 3D — R8 / ProGuard Keep Rules

-keep class com.nitroapex.racing3d.core.** { *; }
-keep class com.nitroapex.racing3d.ads.** { *; }
-keep class com.nitroapex.racing3d.security.** { *; }

# Keep MainActivity & JNI/GL callbacks intact
-keepclassmembers class * extends android.app.Activity {
    public void *(android.view.View);
}

# OkHttp 4 / Okio / Conscrypt optional platform classes
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**
