import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "pl.wsb.watchtime"
    compileSdk = 36

    defaultConfig {
        applicationId = "pl.wsb.watchtime"
        minSdk = 26
        targetSdk = 36
        versionCode = 43
        versionName = "1.2.27"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // Domyślny klucz TMDB działający out-of-the-box
        buildConfigField("String", "TMDB_API_KEY", "\"4e44d9029b1270a757cddc766a1bcb63\"")

        // Zewnętrzne komentarze społeczności (Supabase Free Tier – opcjonalne, z local.properties lub env)
        val localPropsFile = rootProject.file("local.properties")
        val localProps = Properties().apply {
            if (localPropsFile.exists()) {
                localPropsFile.inputStream().use { load(it) }
            }
        }
        val supabaseUrl = (System.getenv("SUPABASE_URL")
            ?: localProps.getProperty("SUPABASE_URL")
            ?: "https://ucgluhnhurjklouwsblq.supabase.co").trim()
        val supabaseAnonKey = (System.getenv("SUPABASE_ANON_KEY")
            ?: localProps.getProperty("SUPABASE_ANON_KEY")
            ?: "sb_publishable_Kal6JWUxT_DdYe0uTZcXgQ_fmNaqfeF").trim()
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            keystorePropsFile.inputStream().use { load(it) }
        }
    }
    val releaseKeystorePath = System.getenv("RELEASE_KEYSTORE_PATH")
        ?: keystoreProps.getProperty("storeFile")
    val resolvedKeystoreFile = releaseKeystorePath?.takeIf { it.isNotBlank() }?.let { path ->
        val f = file(path)
        if (f.exists()) f else rootProject.file(path).takeIf { it.exists() }
    }
    val hasReleaseKeystore = resolvedKeystoreFile != null

    if (hasReleaseKeystore) {
        signingConfigs {
            create("release") {
                storeFile = resolvedKeystoreFile
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                    ?: keystoreProps.getProperty("storePassword")
                    ?: "watchtime123"
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                    ?: keystoreProps.getProperty("keyAlias")
                    ?: "watchtime"
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
                    ?: keystoreProps.getProperty("keyPassword")
                    ?: "watchtime123"
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // Podpisuj debug tym samym kluczem co GitHub Releases, dzięki czemu
            // aktualizacje z GitHuba działają bez błędu „App not installed” również na wersji debug!
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.graphics:graphics-path:1.0.1")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Retrofit + OkHttp + Gson
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)

    // Coil for Posters
    implementation(libs.coil.compose)

    // Google Sign-In & Credentials
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

// Kopiuj aktualny plik app-debug.apk z katalogu tymczasowego poza OneDrive do domyślnej ścieżki IDE (app/build/outputs/apk/debug),
// dzięki czemu przycisk „Run” w VS Code / Android Studio zawsze instaluje najnowszą wersję zamiast starego pliku.
tasks.matching { it.name == "assembleDebug" }.configureEach {
    doLast {
        val builtApk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
        val ideApk = file("${projectDir}/build/outputs/apk/debug/app-debug.apk")
        if (builtApk.exists() && builtApk.canonicalPath != ideApk.canonicalPath) {
            ideApk.parentFile?.mkdirs()
            builtApk.copyTo(ideApk, overwrite = true)
        }
    }
}
