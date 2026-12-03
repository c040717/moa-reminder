import java.util.Properties

// Supabase 주소·공개 키는 저장소에 올리지 않는 local.properties에서 읽는다
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

android {
    namespace = "kr.teamreminder.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "kr.teamreminder.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 24
        versionName = "2.11"
        buildConfigField("String", "SUPABASE_URL", "\"${localProps.getProperty("supabase.url", "")}\"")
        buildConfigField("String", "SUPABASE_KEY", "\"${localProps.getProperty("supabase.key", "")}\"")
        // 카카오 네이티브 앱 키 (local.properties의 kakao.native). 없으면 카카오 로그인 버튼이 안 보인다
        val kakaoKey = localProps.getProperty("kakao.native", "")
        buildConfigField("String", "KAKAO_NATIVE_KEY", "\"$kakaoKey\"")
        manifestPlaceholders["kakaoScheme"] = "kakao$kakaoKey"
        // 네이버 로그인 (local.properties의 naver.id / naver.secret). 네이버 SDK는 앱 안에 두 값을 모두 넣어야 한다.
        // 없으면 네이버 버튼이 안 보인다
        buildConfigField("String", "NAVER_CLIENT_ID", "\"${localProps.getProperty("naver.id", "")}\"")
        buildConfigField("String", "NAVER_CLIENT_SECRET", "\"${localProps.getProperty("naver.secret", "")}\"")
        // 대외활동 공고 풀 (Apps Script 웹 앱 URL, local.properties의 activities.url). 공개 읽기 전용 주소
        buildConfigField("String", "ACTIVITIES_URL", "\"${localProps.getProperty("activities.url", "")}\"")
        // 광고 (AdMob). 디버그(팀 테스트) 빌드는 항상 구글 공식 테스트 광고 → 개발 중에 실제 광고를 눌러 계정이 정지되는 일이 없게.
        // 실제 광고 ID(local.properties의 admob.*)는 아래 release 빌드에만 들어간다
        manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
        buildConfigField("String", "ADMOB_BANNER", "\"\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL", "\"\"")
        buildConfigField("String", "ADMOB_NATIVE", "\"\"")
        buildConfigField("String", "ADMOB_REWARDED", "\"\"")
    }

    // 스토어용 서명 키: 키 파일(keystore/)과 비밀번호(local.properties)는 저장소에 올리지 않는다.
    // App Distribution용 디버그 빌드는 지금처럼 디버그 키를 그대로 쓴다.
    signingConfigs {
        create("release") {
            val path = localProps.getProperty("release.storeFile")
            if (path != null) {
                storeFile = rootProject.file(path)
                storePassword = localProps.getProperty("release.storePassword")
                keyAlias = localProps.getProperty("release.keyAlias")
                keyPassword = localProps.getProperty("release.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 실제 광고 (공개용 APK·스토어용 AAB)
            manifestPlaceholders["admobAppId"] = localProps.getProperty("admob.app", "ca-app-pub-3940256099942544~3347511713")
            buildConfigField("String", "ADMOB_BANNER", "\"${localProps.getProperty("admob.banner", "")}\"")
            buildConfigField("String", "ADMOB_INTERSTITIAL", "\"${localProps.getProperty("admob.interstitial", "")}\"")
            buildConfigField("String", "ADMOB_NATIVE", "\"${localProps.getProperty("admob.native", "")}\"")
            buildConfigField("String", "ADMOB_REWARDED", "\"${localProps.getProperty("admob.rewarded", "")}\"")
            if (localProps.getProperty("release.storeFile") != null) signingConfig = signingConfigs.getByName("release")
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
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    // Firebase: 로그인, 팀·일정·채팅 저장
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")

    // 유리 효과: 카드 뒤 배경을 흐리게 비춘다 (Compose 1.7과 맞는 1.3.1)
    implementation("dev.chrisbanes.haze:haze:1.3.1")

    // 개인 LMS 토큰을 폰 안에 암호화해서 저장
    implementation("androidx.security:security-crypto:1.0.0")

    // 채팅 첨부 사진 미리보기
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Google 로그인: 기기의 계정 선택 창(Credential Manager) → Firebase
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // 카카오 로그인: 카카오톡(또는 카카오 계정) → Supabase "kakao" 함수 → Firebase 커스텀 토큰
    implementation("com.kakao.sdk:v2-user:2.20.6")

    // 네이버 로그인: 네이버 앱(또는 웹 로그인 화면) → Supabase "naver" 함수 → Firebase 커스텀 토큰
    implementation("com.navercorp.nid:oauth:5.10.0")

    // 광고: 대외활동 피드(네이티브)·일정 추가 뒤(전면)·내 정보 맨 아래(배너). 광고 제거 요금제면 안 보임
    implementation("com.google.android.gms:play-services-ads:23.6.0")
}
