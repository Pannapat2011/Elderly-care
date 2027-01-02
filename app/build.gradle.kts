plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "app.familycare.dulae"; compileSdk = 35; buildToolsVersion = "35.0.0"
  defaultConfig { applicationId = "app.familycare.dulae"; minSdk = 26; targetSdk = 35; versionCode = 11; versionName = "5.1.0"; resourceConfigurations += listOf("th", "en") }
  buildTypes { debug { buildConfigField("String", "GRAB_PKG", "\"app.familycare.dulae\"") }; release { buildConfigField("String", "GRAB_PKG", "\"com.grabtaxi.passenger\""); isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro") } }
  buildFeatures { buildConfig = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
  lint { checkReleaseBuilds = true; abortOnError = false; textReport = true }
}
dependencies { implementation("androidx.core:core-ktx:1.15.0"); implementation("androidx.webkit:webkit:1.12.1"); implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1"); implementation("com.onesignal:OneSignal:5.1.29") }
