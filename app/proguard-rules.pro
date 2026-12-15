# ProGuard rules for PrismKey

# PrismKey: keep the IME service + activities (also referenced from the manifest)
-keep class com.prismkey.app.PrismKeyService { *; }
-keep class com.prismkey.app.MainActivity { *; }
-keep class com.prismkey.app.VoiceInputActivity { *; }

# ONNX Runtime Android JNI classes for offline Burmese speech recognition
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

-dontwarn org.jetbrains.annotations.**
