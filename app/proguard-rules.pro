-keepattributes SourceFile,LineNumberTable
-repackageclasses
-allowaccessmodification

# The login webview system's JS bridges are reflective surfaces R8 cannot trace.
-keep class com.quackify.backend.core.webview.** { *; }
-keep class com.quackify.backend.core.auth.LoginFlow { *; }
-keepclasseswithmembernames class * { @android.webkit.JavascriptInterface <methods>; }
