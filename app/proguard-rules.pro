# FINORA Android Release R8 / ProGuard Configuration
# Preserves Firestore reflection-deserialized models, backend contracts, and crash line numbers
# while stripping verbose/debug Logcat calls in minified release builds.

# Preserve stack trace line numbers with obfuscated source filenames for safe crash triage
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Preserve Firestore POJO / Data classes deserialized via DocumentSnapshot.toObject / toObjects
-keep class com.example.core.firebase.** { *; }
-keepclassmembers class com.example.core.firebase.** {
    public <init>(...);
    public <fields>;
    public <methods>;
}

# Preserve Cloud Functions backend contracts, storage validator, export models, ads helper, and notification payloads
-keep class com.example.core.backend.** { *; }
-keep class com.example.core.notifications.** { *; }
-keep class com.example.core.storage.** { *; }
-keep class com.example.core.export.** { *; }
-keep class com.example.core.ads.** { *; }
-keep class com.example.core.security.** { *; }

# Preserve Jetpack Credential Manager & Google Identity Services entry points
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Strip verbose, debug, and info Android Log calls in minified release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
