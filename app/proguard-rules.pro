# Keep Wisteria JavascriptInterface methods
-keepclassmembers class com.sam.wisteria.MainActivity$WisteriaBridge {
    @android.webkit.JavascriptInterface <methods>;
}
