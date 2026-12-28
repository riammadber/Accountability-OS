# Accountability OS — R8 / ProGuard Rules (OPT-09)
-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt

# kotlinx.serialization (Supabase DTOs & local JSON mappers)
-keep,includedescriptorclasses class com.accountabilityos.app.data.remote.**$$serializer { *; }
-keepclassmembers class com.accountabilityos.app.data.remote.** {
    *** Companion;
}
-keepclasseswithmembers class com.accountabilityos.app.data.remote.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.accountabilityos.app.data.remote.** { *; }

# Keep domain enums used with valueOf(...) across Room & Supabase mappers
-keepclassmembers enum com.accountabilityos.domain.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep WorkManager CoroutineWorkers instantiated via reflection
-keep class com.accountabilityos.app.worker.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Ktor / Supabase-kt / SLF4J optional platform classes
-dontwarn org.slf4j.**
-dontwarn io.ktor.**
-dontwarn io.github.jan.supabase.**
-dontwarn kotlinx.atomicfu.**
-dontwarn java.lang.instrument.**
-dontwarn sun.misc.Unsafe
