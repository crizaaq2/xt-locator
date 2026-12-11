# Keep the tiny JavaScript bridge and MCP server entry points.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
