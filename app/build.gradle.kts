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
        versionCode = 1
        versionName = "0.1.0-alpha.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation("org.tukaani:xz:1.10")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
