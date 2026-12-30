
# Keep line numbers for crash stack traces
-keepattributes SourceFile,LineNumberTable

# Gson & TypeToken generics / model serialization
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keep class com.google.common.reflect.TypeCapture { *; }
-keep class com.google.common.reflect.TypeToken { *; }
-keep class com.google.common.reflect.TypeToken$* { *; }
-keep class * extends com.google.common.reflect.TypeToken
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class com.harsh.pdfstudio.model.** { *; }

# Native Pdfium JNI & AndroidPdfViewer callbacks
-keep class com.shockwave.pdfium.** { *; }
-keep class com.github.barteksc.pdfviewer.** { *; }

# PDFBox-Android / BouncyCastle / desktop-only optional classes
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.xml.**
-dontwarn org.apache.commons.logging.**
-dontwarn com.gemalto.jp2.**
-dontwarn org.slf4j.**

# OkHttp / SignalR optional platform references
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

# Dynamic feature reflective entry point + ONNX Runtime JNI
-keep class com.harsh.pdfstudio.paddleocr.feature.FeaturePaddleOcrEntryPointImpl { *; }
-keep class ai.onnxruntime.** { *; }
