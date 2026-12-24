# Keep sherpa-onnx JNI classes and native callbacks intact
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Keep AndroidX / Compose / Coroutines annotations and signatures intact
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# OkHttp optional TLS platform providers not bundled on Android
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn kotlin.annotations.jvm.**
