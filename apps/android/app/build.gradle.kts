plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
 id("com.google.devtools.ksp")
}
val apiUrl = providers.gradleProperty("API_BASE_URL").orElse("https://configure-your-backend.invalid/api/v1/")
android {
 namespace = "com.smartdukaan.pos"
 compileSdk = 35
 defaultConfig {
  applicationId = "com.smartdukaan.pos"
  minSdk = 26
  targetSdk = 35
  versionCode = 2
  versionName = "0.2.0"
  buildConfigField("String", "API_BASE_URL", "\"${apiUrl.get()}\"")
  testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
 }
 buildFeatures { compose = true; buildConfig = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 signingConfigs {
  if (System.getenv("ANDROID_KEYSTORE_PATH") != null) create("production") {
   storeFile = file(System.getenv("ANDROID_KEYSTORE_PATH"))
   storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
   keyAlias = System.getenv("ANDROID_KEY_ALIAS")
   keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
  }
 }
 buildTypes { release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"); signingConfig = signingConfigs.findByName("production") } }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2025.04.01"))
 implementation("androidx.activity:activity-compose:1.10.1")
 // Keep the transitive Fragment runtime compatible with Activity Result contracts.
 implementation("androidx.fragment:fragment-ktx:1.8.6")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("androidx.compose.ui:ui-tooling-preview")
 debugImplementation("androidx.compose.ui:ui-tooling")
 implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
 implementation("androidx.room:room-runtime:2.7.1")
 implementation("androidx.room:room-ktx:2.7.1")
 ksp("androidx.room:room-compiler:2.7.1")
 implementation("androidx.work:work-runtime-ktx:2.10.1")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
 implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
 testImplementation("junit:junit:4.13.2")
}
