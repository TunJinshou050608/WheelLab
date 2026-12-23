plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.wheellab.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.wheellab.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
    }
    signingConfigs {
        getByName("debug") {
            val keyPath = System.getenv("WHEEL_SIGNING_KEY")
            if (!keyPath.isNullOrBlank()) {
                storeFile = file(keyPath)
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { testImplementation("junit:junit:4.13.2") }

// Optional actual native Android Canvas screenshot QA. Test-only dependencies;
// the normal APK and pure gesture unit test task do not include Robolectric.
if (providers.gradleProperty("visualQa").orNull == "true") {
    android.sourceSets.getByName("test").java.srcDir("src/visualTest/java")
    android.testOptions.unitTests.isIncludeAndroidResources = true
    android.testOptions.unitTests.all {
        it.jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED",
            "--add-opens=java.base/java.io=ALL-UNNAMED",
            "--add-opens=java.base/java.nio=ALL-UNNAMED",
            "--add-opens=java.base/java.util=ALL-UNNAMED",
            "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED")
        it.maxHeapSize = "3072m"
        it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        System.getenv("WHEEL_ROBO_SDK")?.let { path -> it.systemProperty("robolectric.dependency.dir", path) }
        System.getenv("WHEEL_VISUAL_OUT")?.let { path -> it.systemProperty("wheel.visual.out", path) }
    }
    dependencies.add("testImplementation", "org.robolectric:robolectric:4.14.1")
}
