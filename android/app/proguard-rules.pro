# Methoden der JS-Brücke werden per Reflection aus der WebView aufgerufen
# und dürfen von R8 weder entfernt noch umbenannt werden.
-keepclassmembers class io.github.ferdiumandroid.FerdiumJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface

# Ressourcen des core-Moduls (ferdium-shim.js) werden per getResourceAsStream geladen.
-keep class io.github.ferdiumandroid.core.WebviewShim { *; }
-keep class io.github.ferdiumandroid.core.Downloads { *; }

# AndroidSVG verweist optional auf Klassen, die es auf Android nicht gibt.
-dontwarn com.caverock.androidsvg.**
