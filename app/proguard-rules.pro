-keepattributes Signature, InnerClasses, EnclosingMethod, Exceptions, *Annotation*, RuntimeVisibleAnnotations, AnnotationDefault, SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# kotlinx.serialization
-keepattributes *Annotation*
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.chomu.app.**$$serializer { *; }
-keepclassmembers class com.chomu.app.** { *** Companion; }
-keepclasseswithmembers @kotlinx.serialization.Serializable class ** { static ** Companion; }

# OkHttp platform warnings
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Strip verbose logs in release
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
