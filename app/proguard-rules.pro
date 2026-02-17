# AutoSync ProGuard Rules

# Keep Google Drive API classes
-keep class com.google.api.services.drive.** { *; }
-keep class com.google.api.client.** { *; }

# Keep Hilt generated classes
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }

# Keep Room entities
-keep class com.autosync.data.database.entity.** { *; }

# Keep Kotlin metadata
-keep class kotlin.Metadata { *; }

# Google HTTP Client
-keep class com.google.api.client.http.** { *; }
-keep class com.google.api.client.json.** { *; }
-keep class com.google.api.client.util.** { *; }

# Apache HTTP Client (used by Google APIs)
-dontwarn org.apache.http.**
-dontwarn android.net.http.**
-dontwarn com.google.api.client.extensions.android.**
-dontwarn com.google.android.gms.**

# javax.naming (not available on Android)
-dontwarn javax.naming.**

# JGSS/Kerberos (not available on Android)
-dontwarn org.ietf.jgss.**

# Guava
-dontwarn com.google.common.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep generic signatures for type safety
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses
