import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// ---------------------------------------------------------------------------
// Version from the git tag: v1.2.3 -> versionName "1.2.3", versionCode 10203.
// CI passes the tag through GITHUB_REF_NAME; locally the latest v* tag is used.
// ---------------------------------------------------------------------------
val tag: String = providers.environmentVariable("GITHUB_REF_NAME")
    .filter { it.matches(Regex("v\\d+\\.\\d+\\.\\d+")) }
    .orElse(
        providers.exec {
            commandLine("git", "describe", "--tags", "--match", "v*", "--abbrev=0")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim() }
    )
    .get()

val versionMatch = Regex("v?(\\d+)\\.(\\d+)\\.(\\d+)").matchEntire(tag)
val appVersionName = versionMatch?.let { "${it.groupValues[1]}.${it.groupValues[2]}.${it.groupValues[3]}" } ?: "0.0.0-dev"
val appVersionCode = versionMatch?.let {
    val (major, minor, patch) = it.destructured.toList().map(String::toInt)
    require(minor < 100 && patch < 100) { "Minor and patch must be below 100 (got $tag)" }
    major * 10000 + minor * 100 + patch
} ?: 1

// ---------------------------------------------------------------------------
// Release signing: env vars (CI, from GitHub secrets) or keystore.properties
// (local, git-ignored). Without either, the release APK is left unsigned.
// ---------------------------------------------------------------------------
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use(::load)
}
fun signingValue(env: String, prop: String): String? =
    providers.environmentVariable(env).orNull?.takeIf { it.isNotBlank() } ?: keystoreProps.getProperty(prop)

val releaseStoreFile = signingValue("TALLY_KEYSTORE_FILE", "storeFile")

android {
    namespace = "io.github.cklithium.tally"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.cklithium.tally" // never change: Obtainium and Android match updates on it
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
        // Repository that "Update food data" downloads foods.json from (latest release asset).
        buildConfigField("String", "FOOD_DATA_URL", "\"https://github.com/${providers.gradleProperty("tally.repo").getOrElse("ck-lithium/tally")}/releases/latest/download/foods.json\"")
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("TALLY_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("TALLY_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("TALLY_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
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

    // No Google-encrypted dependency metadata blob in the APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        // Unit tests read the generated foods.json.

        unitTests.isReturnDefaultValues = true
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

// ---------------------------------------------------------------------------
// data/foods.csv (source of truth) -> foods.json, bundled as an asset and
// attached to every GitHub Release for "Update food data".
// ---------------------------------------------------------------------------
abstract class GenerateFoodsJson : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val csv: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val recipes: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val lines = csv.get().asFile.readLines(Charsets.UTF_8)
        val version = lines.firstOrNull { it.startsWith("# version:") }
            ?.substringAfter(":")?.trim()
            ?: throw GradleException("foods.csv needs a '# version: YYYY-MM-DD' line")
        val rows = lines.filter { it.isNotBlank() && !it.startsWith("#") }.drop(1) // drop header

        fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        fun str(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        fun num(field: String, row: Int): String {
            val v = field.trim().replace(',', '.').toDoubleOrNull()
            if (v == null || v < 0) throw GradleException("foods.csv row $row: '$field' is not a number >= 0")
            return v.toString()
        }

        val ids = mutableSetOf<String>()
        val foods = rows.mapIndexed { i, line ->
            val f = line.split(";")
            if (f.size != 8) throw GradleException("foods.csv row ${i + 1}: expected 8 fields, got ${f.size}: $line")
            val (category, name) = f[0].trim() to f[1].trim()
            if (name.isEmpty()) throw GradleException("foods.csv row ${i + 1}: empty name")
            val id = slug(name)
            if (!ids.add(id)) throw GradleException("foods.csv: duplicate id '$id'")
            val aliases = f[6].split("|").map(String::trim).filter(String::isNotEmpty)
            val units = f[7].split("|").map(String::trim).filter(String::isNotEmpty).map { u ->
                val label = u.substringBefore("=").trim()
                val grams = num(u.substringAfter("=", ""), i + 1)
                """{"label":${str(label)},"grams":$grams}"""
            }
            buildString {
                append("{\"id\":").append(str(id))
                append(",\"name\":").append(str(name))
                append(",\"category\":").append(str(category))
                append(",\"aliases\":[").append(aliases.joinToString(",") { str(it) }).append("]")
                append(",\"per100g\":{\"kcal\":").append(num(f[2], i + 1))
                append(",\"protein\":").append(num(f[3], i + 1))
                append(",\"carbs\":").append(num(f[4], i + 1))
                append(",\"fat\":").append(num(f[5], i + 1)).append("}")
                append(",\"units\":[").append(units.joinToString(",")).append("]}")
            }
        }

        val out = outputDir.get().file("foods.json").asFile
        out.parentFile.mkdirs()
        out.writeText(
            "{\"version\":${str(version)},\"foods\":[\n" + foods.joinToString(",\n") + "\n]}\n",
            Charsets.UTF_8,
        )
        recipes.get().asFile.copyTo(outputDir.get().file("recipes.json").asFile, overwrite = true)
        logger.lifecycle("foods.json: ${foods.size} foods, version $version")
    }
}

val generateFoodsJson = tasks.register<GenerateFoodsJson>("generateFoodsJson") {
    csv.set(rootProject.layout.projectDirectory.file("data/foods.csv"))
    recipes.set(rootProject.layout.projectDirectory.file("data/recipes.json"))
    outputDir.set(layout.buildDirectory.dir("generated/foods"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(generateFoodsJson, GenerateFoodsJson::outputDir)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.androidx.exifinterface)

    testImplementation(libs.junit)
}

tasks.withType<Test>().configureEach {
    dependsOn(generateFoodsJson)
}
