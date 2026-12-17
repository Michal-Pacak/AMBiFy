plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "pl.ambif.ambify"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "pl.ambif.ambify"
        minSdk = 31
        targetSdk = 37
        // -Pambify.versionCode/-Pambify.versionName only for trying out updates on AMBiFy TEST (publish-app.sh).
        versionCode = (project.findProperty("ambify.versionCode") as String?)?.toInt() ?: 35
        versionName = project.findProperty("ambify.versionName") as String? ?: "0.8.2"

        // Fixed server address (HTTPS, works at home and outside since v0.6.10); changed only by an app update.
        // -Pambify.serverUrl=… builds a separate test app ("AMBiFy TEST", own data) against a test
        // server, installed next to the real app so tests never touch the family's sign-in.
        val testServerUrl = project.findProperty("ambify.serverUrl") as String?
        buildConfigField("String", "SERVER_URL", "\"${testServerUrl ?: "https://ambify.pacak.waw.pl"}\"")
        if (testServerUrl != null) applicationIdSuffix = ".test"
        // The test app offers one-tap sign-in with the test server's demo accounts.
        buildConfigField("boolean", "TEST_LOGIN", (testServerUrl != null).toString())

        // -Pambify.kids=true buduje wariant dla telefonów dzieci: zbiera zdarzenia i aktualizuje się z osobnego
        // kanału "kids". Wygląda jak zwykła AMBiFy (ten sam applicationId, ikona i nazwa). Domyślnie wyłączone.
        val kids = (project.findProperty("ambify.kids") as String?) == "true"
        buildConfigField("boolean", "KIDS", kids.toString())

        // 0.7.11: Firebase (push) without Google's plugin: the app's keys from app/google-services.json (not in git,
        // copy on the NAS). Missing file = empty keys = the app works, only without push.
        val firebase = rootProject.file("app/google-services.json").takeIf { it.exists() }?.let { file ->
            @Suppress("UNCHECKED_CAST")
            val json = groovy.json.JsonSlurper().parse(file) as Map<String, Any?>
            val project = json["project_info"] as Map<String, Any?>
            val packageName = "pl.ambif.ambify" + if (testServerUrl != null) ".test" else ""
            @Suppress("UNCHECKED_CAST")
            val client = (json["client"] as List<Map<String, Any?>>).firstOrNull {
                ((it["client_info"] as Map<String, Any?>)["android_client_info"] as Map<String, Any?>)["package_name"] == packageName
            }
            client?.let {
                @Suppress("UNCHECKED_CAST")
                mapOf(
                    "FCM_APP_ID" to (it["client_info"] as Map<String, Any?>)["mobilesdk_app_id"],
                    "FCM_API_KEY" to ((it["api_key"] as List<Map<String, Any?>>).first()["current_key"]),
                    "FCM_PROJECT" to project["project_id"],
                    "FCM_SENDER" to project["project_number"],
                )
            }
        }.orEmpty()
        for (key in listOf("FCM_APP_ID", "FCM_API_KEY", "FCM_PROJECT", "FCM_SENDER")) {
            buildConfigField("String", key, "\"${firebase[key] ?: ""}\"")
        }
        // 0.8.3: the address the server sends the browser back to after signing in to Google (server AMBIFY_GOOGLE_RETURN).
        manifestPlaceholders["googleScheme"] = if (testServerUrl != null) "ambifytest" else "ambify"
        manifestPlaceholders["appLabel"] = if (testServerUrl != null) "AMBiFy TEST" else "@string/app_name"
        manifestPlaceholders["appIcon"] = if (testServerUrl != null) "@mipmap/ic_launcher_test" else "@mipmap/ic_launcher"
        manifestPlaceholders["appRoundIcon"] = if (testServerUrl != null) "@mipmap/ic_launcher_test_round" else "@mipmap/ic_launcher_round"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    // 0.7.11: Google's push channel (FCM) wakes the app for parents' commands; started by hand (Push.kt), no plugin.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}