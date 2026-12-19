plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.zedtv.network"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    minSdk = 24
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

dependencies {
  api(project(":shared:common"))
  api(project(":shared:protocol"))

  api(libs.ktor.server.core)
  api(libs.ktor.server.cio)
  api(libs.ktor.server.websockets)
  api(libs.ktor.server.content.negotiation)
  api(libs.ktor.server.status.pages)

  api(libs.ktor.client.core)
  api(libs.ktor.client.okhttp)
  api(libs.ktor.client.websockets)
  api(libs.ktor.client.content.negotiation)
  api(libs.ktor.serialization.kotlinx.json)

  api(libs.stream.webrtc.android)
  api(libs.zxing.core)
  api(libs.kotlinx.coroutines.android)
  implementation(libs.slf4j.simple)
  implementation(libs.androidx.core.ktx)

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.ktor.server.test.host)
}
