# Arabic Video Studio release shrinking rules (R8 / ProGuard).
# Keep Android entry points, FileProvider, and Media3 pipeline extensions safe.
-keep class com.arabicvideostudio.app.MainActivity { *; }
-keep class com.arabicvideostudio.app.ExportService { *; }
-keep class androidx.core.content.FileProvider { *; }
-keep class * extends androidx.media3.effect.BitmapOverlay { *; }
-keep class * extends androidx.media3.common.audio.BaseAudioProcessor { *; }
-keep class * implements androidx.media3.effect.RgbMatrix { *; }

# Preserve line numbers for readable crash diagnostics.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Media3 / Compose optional reflection annotations.
-dontwarn androidx.media3.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
