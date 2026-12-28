import java.util.Base64
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.example.privatevault"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "com.dhika.app"
        minSdk = 26; targetSdk = 35; versionCode = 25; versionName = "1.5.3"
    }
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("ANDROID_KEYSTORE_PATH") ?: "missing-release-key.jks")
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: ""
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: ""
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".beta3"; versionNameSuffix = "-beta3" }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.android.play:app-update:2.1.0")
    constraints {
        implementation("com.google.guava:guava:33.8.0-android") {
            because("Fixes GHSA-xxph-c9ww-hj94 in the Guava dependency pulled in by Media3")
        }
    }
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("me.zhanghai.android.libarchive:library:1.1.6")
    implementation("io.coil-kt:coil-gif:2.7.0")
}

// Keep the reference WebP lossless across text-only source uploads.
val launcherResources = layout.buildDirectory.dir("generated/dhikaRes")
val prepareLauncher = tasks.register("prepareLauncher") {
    val artwork = file("launcher.b64")
    inputs.file(artwork)
    // Only the launcher has extra breathing room. In-app artwork keeps its size.
    val adaptive = """
        <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
            <background android:drawable="@color/launcher_ink"/>
            <foreground>
                <inset android:drawable="@drawable/dhika_holiday" android:inset="25%"/>
            </foreground>
        </adaptive-icon>
    """.trimIndent()
    inputs.property("adaptive", adaptive)
    outputs.dir(launcherResources)
    doLast {
        launcherResources.get().file("mipmap-anydpi-v26/dhika_launcher.xml").asFile.apply {
            parentFile.mkdirs()
            writeText(adaptive)
        }
        launcherResources.get().file("values/launcher.xml").asFile.apply {
            parentFile.mkdirs()
            writeText("""<resources><color name="launcher_ink">#0F131E</color></resources>""")
        }
        launcherResources.get().file("drawable-xxxhdpi/dhika_holiday.webp").asFile.apply {
            parentFile.mkdirs()
            writeBytes(Base64.getMimeDecoder().decode(artwork.readText()))
        }
    }
}
android.sourceSets.getByName("main").res.srcDir(launcherResources)
tasks.named("preBuild") { dependsOn(prepareLauncher) }

// Debug-only overlays keep production branding and the signed app ID unchanged.
val betaResources = layout.buildDirectory.dir("generated/astraBetaRes")
val prepareBetaBranding = tasks.register("prepareBetaBranding") {
    outputs.dir(betaResources)
    doLast {
        fun resource(path: String, xml: String) {
            betaResources.get().file(path).asFile.apply {
                parentFile.mkdirs()
                writeText(xml.trimIndent())
            }
        }
        resource("values/beta.xml", """
            <resources>
                <string name="app_name">Astra Vault Beta 3</string>
                <color name="beta_ink">#1B1039</color>
            </resources>
        """)
        resource("mipmap-anydpi-v26/dhika_launcher.xml", """
            <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
                <background android:drawable="@color/beta_ink"/>
                <foreground android:drawable="@drawable/astra_beta"/>
            </adaptive-icon>
        """)
        resource("drawable/astra_beta.xml", """
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                xmlns:aapt="http://schemas.android.com/aapt"
                android:width="108dp" android:height="108dp"
                android:viewportWidth="108" android:viewportHeight="108">
                <path android:fillType="evenOdd"
                    android:pathData="M47,30 Q54,19 61,30 L79,60 C82,67 75,72 69,68 L60,62 Q54,58 48,62 L39,68 C33,72 26,67 29,60 Z M51,37 Q54,32 57,37 L68,56 Q70,61 65,58 Q54,49 43,58 Q38,61 40,56 Z">
                    <aapt:attr name="android:fillColor">
                        <gradient android:startX="54" android:startY="24" android:endX="54" android:endY="70"
                            android:startColor="#F0D6FF" android:centerColor="#BD8BFF" android:endColor="#8555FF"/>
                    </aapt:attr>
                </path>
                <path android:fillColor="#DCC8FF" android:pathData="M40,69 H68 A6,6 0,0 1,68,81 H40 A6,6 0,0 1,40,69 Z"/>
                <path android:strokeColor="#26114F" android:strokeWidth="1.55" android:strokeLineJoin="round"
                    android:pathData="M42,78 V72 H45 C48,72 48,75 45,75 H42 M45,75 C48,75 48,78 45,78 H42 M54,72 H49.5 V78 H54 M49.5,75 H53.3 M55.5,72 H61 M58.25,72 V78.7 M61.5,78.5 L64.2,72 H65 L67.7,78.5 M62.5,76.5 H66.7"/>
            </vector>
        """)
    }
}
android.sourceSets.getByName("debug").res.srcDir(betaResources)
tasks.matching { it.name == "preDebugBuild" }.configureEach { dependsOn(prepareBetaBranding) }
