# ProGuard rules for WatchTime
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class pl.wsb.watchtime.data.remote.model.** { *; }
