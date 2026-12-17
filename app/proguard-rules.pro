# ProGuard / R8 rules for WatchTime (Google Play Release)

# Gson & JSON models
-keepattributes Signature
-keepattributes *Annotation*
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class pl.wsb.watchtime.data.remote.model.** { *; }
-keep class pl.wsb.watchtime.data.remote.SupabaseCommentDto { *; }
-keep class pl.wsb.watchtime.data.remote.SupabaseInsertCommentRequest { *; }
-keep class pl.wsb.watchtime.data.remote.SupabaseLikeRequest { *; }
-keep class pl.wsb.watchtime.data.remote.FriendWatchingItem { *; }
-keep class pl.wsb.watchtime.domain.model.FriendProfileItem { *; }
-keep class pl.wsb.watchtime.data.remote.SupabaseUserProfileDto { *; }
-keep class pl.wsb.watchtime.data.remote.SupabaseFriendshipDto { *; }
-keep class pl.wsb.watchtime.data.update.GitHubReleaseDto { *; }
-keep class pl.wsb.watchtime.data.update.GitHubAssetDto { *; }
-keep class pl.wsb.watchtime.data.local.entity.** { *; }
-keep class pl.wsb.watchtime.data.sync.SyncPayload { *; }
-keep class pl.wsb.watchtime.data.sync.GoogleUserProfile { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Retrofit
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn kotlin.Unit
-dontwarn retrofit2.KotlinExtensions
-dontwarn retrofit2.KotlinExtensions$*

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
