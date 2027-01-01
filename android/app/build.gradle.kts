plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val emulador = providers.gradleProperty("emulador").isPresent

android {
    namespace = "mx.digipyme.bark"
    compileSdk = 35

    defaultConfig {
        applicationId = "mx.digipyme.bark"
        minSdk = 28          // Android 9: lo que pide llama.cpp
        targetSdk = 35
        versionCode = providers.gradleProperty("codigo").map { it.toInt() }.getOrElse(13)
        versionName = providers.gradleProperty("nombre").getOrElse("0.13.0")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Los teléfonos actuales son arm64; x86_64 solo hace falta en el emulador.
        ndk { abiFilters += if (emulador) listOf("x86_64") else listOf("arm64-v8a") }
    }

    sourceSets["main"].kotlin.srcDir("src/main/kotlin")
    sourceSets["test"].kotlin.srcDirs("src/test/kotlin", "src/compartido/kotlin")
    sourceSets["androidTest"].kotlin.srcDirs("src/androidTest/kotlin", "src/compartido/kotlin")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // El servidor del modelo se ejecuta como archivo, así que debe quedar extraído al instalar.
    // Lo grabado se lee directo del APK, sin copiarlo ni descomprimirlo.
    androidResources { noCompress += "bin" }
    packaging { jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/libllama*.so" } }
    lint { abortOnError = true; checkReleaseBuilds = false; disable += setOf("HardcodedText", "SetTextI18n", "OldTargetApi", "GradleDependency") }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // Bark no usa AndroidX ni otras librerías: solo Kotlin, sherpa-onnx (oído, voz y detección de voz), ONNX Runtime (quitar el fondo) y ZXing (leer códigos QR y de barras).
    implementation(files("libs/sherpa-onnx.jar", "libs/onnxruntime.jar"))
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1") // el mismo org.json de Android, solo para las pruebas en la PC
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

tasks.matching { it.name == "preBuild" }.configureEach {
    doFirst {
        if (!file("libs/onnxruntime.jar").exists()) throw GradleException("Primero corre: python herramientas/preparar.py")
    }
}
