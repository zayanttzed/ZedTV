plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.google.devtools.ksp)
}

android {
  namespace = "com.zedtv.database"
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
  api(libs.androidx.room.runtime)
  api(libs.androidx.room.ktx)
  ksp(libs.androidx.room.compiler)
  api(libs.androidx.datastore.preferences)
  implementation(libs.kotlinx.coroutines.android)
  testImplementation(libs.junit)
}
