
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
    id("kotlin-kapt")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.mticon.mentorapp"
    compileSdk = 35

    defaultConfig {

        applicationId = "com.mticon.mentorapp"
        minSdk = 24
        targetSdk = 35
        versionCode = 13
        versionName = "1.0.12"

        buildConfigField("String", "MENTORAPP_WEB_URL", "\"https://mentorapp.co.za/\"")
        buildConfigField("String", "MENTORAPP_SOCKET_URL", "\"https://mentorapp.co.za:3000\"")
        manifestPlaceholders["mentorAppLinkHost"] = "mentorapp.co.za"
        manifestPlaceholders["mentorAppLinkScheme"] = "mentorapp"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        create("local") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".local"
            matchingFallbacks += listOf("debug")
            resValue("string", "app_name", "MentorApp Local")
            buildConfigField("String", "MENTORAPP_WEB_URL", "\"http://localhost:8000/\"")
            buildConfigField("String", "MENTORAPP_SOCKET_URL", "\"http://localhost:3000\"")
            manifestPlaceholders["mentorAppLinkHost"] = "localhost"
            manifestPlaceholders["mentorAppLinkScheme"] = "mentorapp-local"
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    kapt {
        correctErrorTypes = true
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)

    implementation(libs.androidx.cardview)
    implementation(libs.androidx.security.crypto.ktx)

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")

    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.google.code.gson:gson:2.10.1")

    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // Lessons feature — JSON lesson parsing — ADDED
    implementation(libs.kotlinx.serialization.json)

    implementation("com.github.bumptech.glide:glide:4.16.0")
    kapt("com.github.bumptech.glide:compiler:4.16.0")
    implementation("com.github.bumptech.glide:okhttp3-integration:4.16.0")

    implementation(libs.androidx.tools.core)
    implementation(libs.volley)

    implementation(libs.androidx.core.animation)
    implementation("androidx.webkit:webkit:1.8.0")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0-alpha01")
    implementation("com.github.chrisbanes:PhotoView:2.3.0")

    implementation("de.hdodenhof:circleimageview:3.1.0")

    // ✅ Room Database - UPDATED (fixes Kotlin metadata 2.1.0 issue)
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    kapt("androidx.room:room-compiler:2.8.4")

    implementation("io.socket:socket.io-client:2.1.0") {
        exclude(group = "org.json", module = "json")
    }

    implementation("androidx.viewpager2:viewpager2:1.0.0")

    // On-device text recognition — used ONLY by liveanalysis/annotate to read the
    // price axis off a chart screenshot so trade levels can be drawn on it.
    //
    // The UNBUNDLED variant: the model and its native pipeline live in Google
    // Play Services rather than in the APK. The bundled artifact
    // (com.google.mlkit:text-recognition) was the entire native-library
    // footprint of this app — ~29 MB across four ABIs — for one feature that
    // degrades gracefully without it. Play Services fetches the model on
    // install (see the DEPENDENCIES meta-data in the manifest); until it lands,
    // PriceAxisReader simply returns null and the plain screenshot is shown.
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
}