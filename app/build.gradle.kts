import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val pikafishNetworkName = "pikafish.nnue"
val pikafishNetworkSize = 50_308_806L
val pikafishNetworkSha256 = "071aefc0730e124876a97609a4a75624d62fa5d3155858c9646a1a8272e9e458"
val pikafishAssetsDir = layout.buildDirectory.dir("generated/pikafishAssets")
val pikafishNetworkFile = pikafishAssetsDir.map { it.file(pikafishNetworkName) }

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

val preparePikafishNetwork by tasks.registering {
    outputs.file(pikafishNetworkFile)
    doLast {
        val output = pikafishNetworkFile.get().asFile
        if (output.exists() && output.length() == pikafishNetworkSize &&
            sha256(output) == pikafishNetworkSha256
        ) return@doLast

        output.parentFile.mkdirs()
        val temporary = File(output.parentFile, "$pikafishNetworkName.part")
        temporary.delete()
        val connection = URL(
            "https://github.com/official-pikafish/Networks/releases/download/master-net/$pikafishNetworkName"
        ).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 60_000
        connection.instanceFollowRedirects = true
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw GradleException("Pikafish NNUE download failed: HTTP ${connection.responseCode}")
            }
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { outputStream -> input.copyTo(outputStream) }
            }
        } catch (error: Exception) {
            temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
        if (temporary.length() != pikafishNetworkSize || sha256(temporary) != pikafishNetworkSha256) {
            temporary.delete()
            throw GradleException("Pikafish NNUE size/SHA-256 verification failed")
        }
        if (!temporary.renameTo(output)) {
            temporary.delete()
            throw GradleException("Could not place Pikafish NNUE in generated APK assets")
        }
    }
}

android {
    namespace = "com.jjchess.assistant"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.jjchess.assistant"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++20"
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    sourceSets.getByName("main").assets.srcDir(pikafishAssetsDir)
}

tasks.named("preBuild").configure {
    dependsOn(preparePikafishNetwork)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
