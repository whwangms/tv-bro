# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /Users/fedex/libs/android_sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Add any project specific keep options here:

-keep class com.phlox.tvwebbrowser.webengine.webview.WebViewWebEngine { *; }

-keepclassmembers class com.phlox.tvwebbrowser.model.** {
   public *;
}
-keepclassmembers class com.phlox.tvwebbrowser.webengine.webview.AndroidJSInterface {
   public *;
   private *;
}

-keepattributes *Annotation*
-keepclassmembers class * {
   @android.webkit.JavascriptInterface <methods>;
}
-keep class com.phlox.tvwebbrowser.webengine.webview.WebViewDesktopEnv$Bridge { *; }
-keep class com.phlox.tvwebbrowser.webengine.webview.WebViewPageZoom$Bridge { *; }


#-keepclasseswithmembers class com.phlox.tvwebbrowser.model.** {
#    <fields>;
#}