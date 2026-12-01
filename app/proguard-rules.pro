# libVLC is called from native code, so its classes must keep their names.
-keep class org.videolan.** { *; }
-dontwarn org.videolan.**
