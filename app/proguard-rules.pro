# Keep the JNI bridge class and its native methods.
-keep class com.swiftfile.app.core.RustCore { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
