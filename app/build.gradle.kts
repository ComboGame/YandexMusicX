plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
}

val nativeOutput = layout.buildDirectory.dir("generated/audio/jniLibs")
val api = 28
android {
    namespace = "ru.combogame.yamusicx"
    compileSdk = 37
    ndkVersion = libs.versions.ndk.get()
    defaultConfig {
        applicationId = "ru.combogame.yamusicx"
        minSdk = api
        ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        targetSdk = 36
        versionCode = 23
        versionName = "0.11.8"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes { debug { applicationIdSuffix = ".debug" } }
    buildFeatures { compose = true }
    sourceSets["main"].jniLibs.directories.add(nativeOutput.get().asFile.path)
}

val ndkDir = androidComponents.sdkComponents.sdkDirectory.map { it.dir("ndk/" + libs.versions.ndk.get()) }
val buildAudio = tasks.register<Exec>("buildAudio") {
    val source = rootProject.file("native/audio")
    workingDir(source)
    inputs.files(source.resolve("src"), source.resolve("Cargo.toml"), source.resolve("Cargo.lock"), rootProject.file("rust-toolchain.toml"))
    inputs.property("ndk", libs.versions.ndk.get())
    inputs.property("minSdk", api)
    outputs.dir(nativeOutput)
    environment("ANDROID_NDK_HOME", ndkDir.get().asFile)
    environment("CARGO_TARGET_DIR", layout.buildDirectory.dir("cargo").get().asFile)
    commandLine("cargo", "ndk", "-t", "arm64-v8a", "-t", "armeabi-v7a", "-t", "x86_64", "--platform", api,
        "-o", nativeOutput.get().asFile, "build", "--release", "--locked")
}
tasks.named("preBuild") { dependsOn(buildAudio) }

dependencies {
    implementation(platform(libs.bom))
    implementation(libs.material)
    implementation(libs.icons)
    implementation(libs.activity)
    implementation(libs.lifecycle)
    implementation(libs.navigation)
    implementation(libs.palette)
    implementation(libs.haze)
    implementation(libs.player)
    implementation(libs.session)
    implementation(libs.coil)
    implementation(libs.network)
    implementation(libs.okhttp)
    testImplementation(libs.json)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.bom))
    androidTestImplementation(libs.runner)
    androidTestImplementation(libs.composeTest)
}
