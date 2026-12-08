# Retain file names and line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# kotlinx.serialization (polymorphic, contextual, and generated $$serializer companions)
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-dontwarn kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.zhmushan.vicu.core.model.** { *; }
-keep,includedescriptorclasses class com.zhmushan.vicu.core.network.**$$* { *; }
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <methods>;
    @kotlinx.serialization.SerialName <fields>;
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static final <1>$Companion Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    static **$Companion Companion;
}
-keepclasseswithmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** serializer();
}
-keep class <1>$** { *; }

# Ktor / OkHttp / Coroutines / Java NIO optional platform backends
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn sun.misc.Unsafe
-dontwarn java.lang.invoke.StringConcatFactory
-dontwarn kotlinx.atomicfu.**
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keep class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }

# Room SQLite & DAOs
-keep class * extends androidx.room.RoomDatabase { *; }
-dontwarn androidx.room.paging.**
-keep class com.zhmushan.vicu.core.storage.cache.** { *; }

# Android Keystore & Hardware ECDSA P-256 signing
-keep class com.zhmushan.vicu.core.storage.** { *; }
-keep class com.zhmushan.vicu.core.network.signing.** { *; }

# Haze Liquid Glass & Lucide Compose vector icons
-dontwarn dev.chrisbanes.haze.**
-keep class com.composables.icons.lucide.** { *; }

# Compose runtime & Parcelables / ViewModels
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class com.zhmushan.vicu.BuildConfig { *; }
