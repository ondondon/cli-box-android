plugins { id("com.android.application") }

android {
    namespace = "com.clibox"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.clibox"
        minSdk = 26
        // Sideload only. PRoot executes downloaded tools in app-private storage.
        //noinspection ExpiredTargetSdkVersion
        targetSdk = 28
        versionCode = 3
        versionName = "0.1.0-alpha.3"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("org.tukaani:xz:1.10")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.json:json:20240303")
}
