# SnapRecipe Release R8 / ProGuard Rules

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep Kotlinx Serialization generated serializers & Navigation 3 route keys
-keep,includedescriptorclasses class com.recipesnap.app.**$$serializer { *; }
-keepclassmembers class com.recipesnap.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.recipesnap.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.recipesnap.app.** { *; }

# Keep Room entities & DAOs
-keep class com.recipesnap.app.data.local.** { *; }

# Keep AppWidget provider referenced from AndroidManifest
-keep class com.recipesnap.app.widget.RecipeScanWidgetProvider { *; }

# Keep ONNX Runtime JNI bindings
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Keep ML Kit & Google Play Services optional references cleanly
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
-dontwarn org.slf4j.**
