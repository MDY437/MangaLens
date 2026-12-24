# ONNX Runtime
-keep class ai.onnxruntime.** { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.mangalens.offline.**$$serializer { *; }
-keepclassmembers class com.mangalens.offline.** {
    *** Companion;
}
-keepclasseswithmembers class com.mangalens.offline.** {
    kotlinx.serialization.KSerializer serializer(...);
}
