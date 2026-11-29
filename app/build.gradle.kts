import java.util.Properties

plugins{
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services")
}

// 개인 PC에만 두는 값(API 키 등)은 Git에 올리지 않는 local.properties에서 읽는다
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.example.viewit"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.viewit"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 코드에서는 BuildConfig.YOUTUBE_API_KEY로 사용. 값이 없으면 빈 문자열
        buildConfigField(
            "String",
            "YOUTUBE_API_KEY",
            "\"${localProperties.getProperty("YOUTUBE_API_KEY", "")}\""
        )
    }

    buildFeatures {
        buildConfig = true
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
    viewBinding {
        enable = true
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:35.1.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    implementation("com.google.firebase:firebase-auth")

    implementation("com.google.firebase:firebase-firestore")
    // 프로필 사진 업로드 (3.2). 버전은 위 Firebase BoM이 정한다
    implementation("com.google.firebase:firebase-storage")
    // 푸시 알림: 내 평가에 좋아요·댓글이 달리면 알림 (서버 함수 functions/index.js가 보냄)
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.firebaseui:firebase-ui-firestore:10.0.0")
    implementation("androidx.paging:paging-runtime:3.5.3")
    // 목록을 맨 위에서 당겨 새로고침하는 UI.
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")

    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // YouTube 계정 연동 (6.3). youtube.readonly 권한을 받는 Authorization API.
    // 위 credentials-play-services-auth가 이미 같은 버전을 끌어오므로, 직접 쓰는 만큼 버전만 명시한다
    implementation("com.google.android.gms:play-services-auth:21.1.1")

    // 썸네일 이미지 불러오기·캐시 (4.1)
    implementation("com.github.bumptech.glide:glide:5.0.9")

    // 앱 안 YouTube 플레이어 (4.2). YouTube 공식 IFrame 플레이어를 WebView로 감싼 라이브러리
    implementation("com.pierfrancescosoffritti.androidyoutubeplayer:core:13.1.0")
}
