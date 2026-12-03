plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Wersja z gita (jak w 39player): build = commit zmieniający aplikację (folder app/); niezacommitowane zmiany
// w app/ to kolejny build. Build 37 (3.12.2026) to wersja 1.0.0, każdy następny podnosi ją o 0.0.1.
// versionCode = numer buildu, więc kolejne wersje instalują się na telefonie jako aktualizacje.
val firstBuildOf1_0 = 37

fun gitOut(vararg args: String): String = providers.exec {
    commandLine("git", *args)
    workingDir = rootDir
    isIgnoreExitValue = true
}.standardOutput.asText.getOrElse("").trim()

val appCommits = gitOut("rev-list", "--count", "HEAD", "--", "app").toIntOrNull() ?: 0
val appDirty = gitOut("status", "--porcelain", "--", "app").isNotEmpty()
val buildNumber = if (appCommits == 0) firstBuildOf1_0 else appCommits + (if (appDirty) 1 else 0)
val gitCommit = gitOut("rev-parse", "--short", "HEAD").ifEmpty { "?" } + (if (appDirty) "+" else "")

android {
    namespace = "io.github.senk39.droid39"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.senk39.droid39"
        minSdk = 33
        targetSdk = 37
        versionCode = buildNumber
        versionName = "1.0.${(buildNumber - firstBuildOf1_0).coerceAtLeast(0)}"
        buildConfigField("int", "BUILD_NUMBER", buildNumber.toString())
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Aplikacja osobista: wersja release podpisana kluczem debug z tego komputera,
            // dzięki czemu kolejne wersje instalują się na telefonie jako aktualizacje.
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/*.kotlin_module",
            )
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        // API Media3 oznaczone @UnstableApi są tu używane świadomie (źródła danych, sesja)
        disable += setOf("UnsafeOptInUsageError")
    }
}

// wzorcowe pliki formatów (protocol/) – zmiana któregoś musi uruchomić testy jednostkowe ponownie
tasks.withType<Test>().configureEach {
    inputs.dir(rootProject.file("protocol")).withPropertyName("protocol").withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-service:2.11.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-datasource:$media3")
    implementation("androidx.media3:media3-database:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // SMB2/3 (udział sieciowy NAS) – smbj z BouncyCastle (MD4/NTLM bez dostawcy JCA)
    implementation("com.hierynomus:smbj:0.15.0")
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")

    testImplementation("junit:junit:4.13.2")
    // wspólne testy formatów z PC (protocol/): prawdziwe org.json (android.jar ma tylko atrapy) i SQLite na JVM
    testImplementation("org.json:json:20240303")
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.3")
}
