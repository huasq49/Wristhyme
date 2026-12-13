plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
 namespace = "cn.tolike.watchmusic"
 compileSdk = 35
 defaultConfig { applicationId = "cn.tolike.wristhyme"; minSdk = 23; targetSdk = 35; versionCode = 222; versionName = "2.2.2" }
 flavorDimensions += "device"
 productFlavors {
  create("watch") {
   versionCode = 222
   versionName = "2.2.2"
   dimension = "device"
   buildConfigField("boolean", "WATCH_BUILD", "true")
   buildConfigField("String", "UPDATE_FEED", "\"latest-watch.json\"")
   buildConfigField("String", "APK_PREFIX", "\"Wristhyme\"")
   resValue("string", "app_name", "Wristhyme")
  }
  create("phone") {
   versionCode = 222
   versionName = "2.2.2"
   dimension = "device"
   applicationId = "cn.tolike.wristhyme.phone"
   buildConfigField("boolean", "WATCH_BUILD", "false")
   buildConfigField("String", "UPDATE_FEED", "\"latest-phone.json\"")
   buildConfigField("String", "APK_PREFIX", "\"Wristhyme-Phone\"")
   resValue("string", "app_name", "Wristhyme")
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
 sourceSets.getByName("main").assets.setSrcDirs(emptyList<String>())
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
}
