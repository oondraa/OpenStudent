// OpenŠtudent for Android: a Trusted Web Activity. The app is the web app (openstudent.opensisakhk.workers.dev) full
// screen in Chrome, without the address bar once the site's /.well-known/assetlinks.json vouches for this signing key.
// Updates of the web app need no new APK; a new APK is only for a new address, icon or name.
import java.util.Properties

plugins {
    id("com.android.application")
}

val host = "openstudent.opensisakhk.workers.dev"

android {
    namespace = "io.github.oondraa.openstudent"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.oondraa.openstudent"
        minSdk = 23
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        manifestPlaceholders["host"] = host
        manifestPlaceholders["launchUrl"] = "https://$host/"
    }

    // Release key from keystore.properties (never in git): every update must be signed with the same key, and the
    // key's SHA-256 is in public/.well-known/assetlinks.json of the web app.
    val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation("com.google.androidbrowserhelper:androidbrowserhelper:2.5.0")
}
