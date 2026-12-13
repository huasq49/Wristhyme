plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
 namespace = "cn.tolike.watchmusic"
 compileSdk = 35
 defaultConfig {
  applicationId = "cn.tolike.wristhyme.local"
  minSdk = 23
  targetSdk = 35
  versionCode = 100
  versionName = "1.0.0"
  testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  ndk { abiFilters += setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64") }
 }
 ndkVersion = "29.0.13113456"
 externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.31.0" } }
 flavorDimensions += "device"
 productFlavors {
  create("watch") {
   dimension = "device"
   buildConfigField("boolean", "WATCH_BUILD", "true")
   buildConfigField("String", "UPDATE_FEED", "\"latest-watch.json\"")
   buildConfigField("String", "APK_PREFIX", "\"Wristhyme-Local-Watch\"")
   resValue("string", "app_name", "Wristhyme 本地解析")
  }
  create("phone") {
   dimension = "device"
   applicationId = "cn.tolike.wristhyme.local.phone"
   buildConfigField("boolean", "WATCH_BUILD", "false")
   buildConfigField("String", "UPDATE_FEED", "\"latest-phone.json\"")
   buildConfigField("String", "APK_PREFIX", "\"Wristhyme-Local-Phone\"")
   resValue("string", "app_name", "Wristhyme 本地解析")
  }
 }
 buildFeatures { compose = true; buildConfig = true }
 // Opt-in applies only when explicitly requested by the isolated watch build.
 if (providers.gradleProperty("watchLintOptIn").orNull == "true") {
  require(gradle.startParameter.taskNames.all { it.contains("Watch", ignoreCase = true) }) { "Watch-only lint opt-in cannot be used for phone tasks" }
  lint { lintConfig = file("src/watch/lint.xml") }
 }
 if (providers.gradleProperty("phoneLintOptIn").orNull == "true") {
  require(gradle.startParameter.taskNames.all { it.contains("Phone", ignoreCase = true) })
  lint { lintConfig = file("src/phone/lint.xml") }
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
dependencies {
 add("watchImplementation", "androidx.recyclerview:recyclerview:1.4.0")
 add("watchImplementation", "androidx.viewpager2:viewpager2:1.1.0")
  // ViewPager2 otherwise brings Fragment 1.1.0, incompatible with Activity Result APIs.
  add("watchImplementation", "androidx.fragment:fragment:1.8.6")
 implementation("androidx.activity:activity-compose:1.10.1")
 // Expressive APIs are public in this alpha; stable 1.4.0 hides them.
 implementation("androidx.compose.material3:material3:1.4.0-alpha18")
 implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
 implementation("androidx.media3:media3-exoplayer:1.7.1")
 implementation("androidx.media3:media3-session:1.7.1")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.robolectric:robolectric:4.14.1")
 androidTestImplementation("androidx.test:runner:1.6.2")
}
