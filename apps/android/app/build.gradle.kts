import java.net.URI

plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
 id("com.google.devtools.ksp")
}
val apiUrl = providers.gradleProperty("API_BASE_URL").orElse("https://configure-your-backend.invalid/api/v1/")
val signingVariables = listOf("ANDROID_KEYSTORE_PATH", "ANDROID_KEYSTORE_PASSWORD", "ANDROID_KEY_ALIAS", "ANDROID_KEY_PASSWORD")
val hasExternalSigning = signingVariables.all { !System.getenv(it).isNullOrBlank() }
require(hasExternalSigning || signingVariables.none { !System.getenv(it).isNullOrBlank() }) { "External signing configuration is incomplete" }
val stagingApi = providers.gradleProperty("STAGING_API_BASE_URL").orElse("https://configure-staging.invalid/api/v1/")
fun safeStagingApi(): String {
 val value=stagingApi.get()
 val uri=runCatching { URI(value) }.getOrElse { error("Invalid staging API URL") }
 require(uri.scheme=="https" && uri.host!=null && !uri.host.endsWith(".invalid") && uri.host!="localhost" &&
   !uri.host.matches(Regex("[0-9.]+")) && !uri.host.contains(":") && uri.rawUserInfo==null && uri.rawQuery==null && uri.rawFragment==null && uri.path=="/api/v1/" && !value.contains('"') && !value.contains('\\')) {
  "STAGING_API_BASE_URL must be an approved HTTPS hostname ending in /api/v1/, without credentials/query/fragment"
 }
 return value
}
android {
 namespace = "com.smartdukaan.pos"
 compileSdk = 35
 defaultConfig {
  applicationId = "com.smartdukaan.pos"
  manifestPlaceholders["appLabel"] = "Smart Dukaan POS"
  minSdk = 26
  targetSdk = 35
  versionCode = providers.gradleProperty("ANDROID_VERSION_CODE").orElse("2").get().toInt().also { require(it>0) }
  versionName = "0.2.0"
  buildConfigField("String", "API_BASE_URL", "\"${apiUrl.get()}\"")
  testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
 }
 buildFeatures { compose = true; buildConfig = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 signingConfigs {
  if (hasExternalSigning) create("external") {
   storeFile = file(System.getenv("ANDROID_KEYSTORE_PATH"))
   storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
   keyAlias = System.getenv("ANDROID_KEY_ALIAS")
   keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
  }
 }
 buildTypes { release { isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"); signingConfig = signingConfigs.findByName("external") }
  create("staging") {
   initWith(getByName("release"))
   applicationIdSuffix = ".staging"
   manifestPlaceholders["appLabel"] = "Smart Dukaan POS - Staging"
   versionNameSuffix = "-staging"
   matchingFallbacks += listOf("release")
   buildConfigField("String", "API_BASE_URL", "\"${stagingApi.get()}\"")
  }
 }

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

// Reference debug/unsigned release CI stays available. Staging can never silently
// fall back to debug/unsigned signing or the invalid placeholder API endpoint.
tasks.matching { it.name == "preStagingBuild" }.configureEach {
 doFirst {
  require(hasExternalSigning) { "Staging requires all four externally supplied ANDROID signing variables" }
  require(file(System.getenv("ANDROID_KEYSTORE_PATH")).isFile) { "External signing file is unavailable" }
  safeStagingApi()
 }
}

// Resolve each shipped/reference variant, including transitives, into a portable
// CycloneDX inventory. This does not build/sign staging or use release secrets.
tasks.register("securityBom") {
 val output = layout.buildDirectory.file("reports/security/bom.json")
 outputs.file(output)
 doLast {
  val components = listOf("debugRuntimeClasspath", "releaseRuntimeClasspath", "stagingRuntimeClasspath")
   .flatMap { name ->
    val configuration = configurations.getByName(name)
    configuration.resolvedConfiguration.rethrowFailure()
    configuration.incoming.resolutionResult.allComponents.mapNotNull {
     it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier
    }
   }.distinctBy { "${it.group}:${it.module}:${it.version}" }.sortedBy { "${it.group}:${it.module}:${it.version}" }
   .map { id -> mapOf("type" to "library", "group" to id.group, "name" to id.module,
    "version" to id.version, "purl" to "pkg:maven/${id.group}/${id.module}@${id.version}") }
  val report = mapOf("bomFormat" to "CycloneDX", "specVersion" to "1.5", "version" to 1, "components" to components)
  output.get().asFile.apply { parentFile.mkdirs(); writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(report))) }
  check(components.isNotEmpty()) { "Empty Android runtime inventory" }
 }
}
