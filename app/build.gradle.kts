import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.time.Instant
import java.util.zip.ZipFile

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.xenakis.comfychair"
    minSdk = 24
    targetSdk = 36
    versionCode = 16
    versionName = "16.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD") ?: "comfychair-release"
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD") ?: "comfychair-release"
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

abstract class BundleDevSourceAssetsTask : DefaultTask() {
  @get:org.gradle.api.tasks.Internal
  abstract val rootRepoDir: DirectoryProperty

  @get:org.gradle.api.tasks.Internal
  abstract val appModuleDir: DirectoryProperty

  @get:org.gradle.api.tasks.Input
  abstract val appVersion: Property<String>

  @get:org.gradle.api.tasks.OutputDirectory
  abstract val outputDir: DirectoryProperty

  @org.gradle.api.tasks.TaskAction
  fun bundle() {
    val rootDirFile = rootRepoDir.get().asFile
    val appProjectDirFile = appModuleDir.get().asFile
    val outDirFile = outputDir.get().asFile
    val appVersionStr = appVersion.get()

    val devsourceRoot = outDirFile.resolve("devsource")
    if (devsourceRoot.exists()) {
      devsourceRoot.deleteRecursively()
    }
    devsourceRoot.mkdirs()

    fun runGitCommand(vararg args: String): String {
      return try {
        val process = ProcessBuilder(args.toList())
          .directory(rootDirFile)
          .redirectErrorStream(true)
          .start()
        val output = process.inputStream.bufferedReader().readText().trim()
        val exitCode = process.waitFor()
        if (exitCode == 0) output else ""
      } catch (_: Exception) {
        ""
      }
    }

    val rawSha = runGitCommand("git", "rev-parse", "HEAD")
    val hasRealGitCommit = rawSha.matches(Regex("^[0-9a-fA-F]{40}$"))
    val builtAtIso = Instant.now().toString()

    val buildInfoJson = if (hasRealGitCommit) {
      val porcelain = runGitCommand("git", "status", "--porcelain")
      val dirtyLines = porcelain.lines().filter { it.isNotBlank() }
      val gitDirty = dirtyLines.isNotEmpty()
      val uncommittedCount = dirtyLines.size
      """
      {
        "baseline_kind": "git_commit",
        "git_available": true,
        "git_sha": "$rawSha",
        "git_dirty": $gitDirty,
        "uncommitted_changes_count": $uncommittedCount,
        "built_at": "$builtAtIso",
        "app_version": "$appVersionStr",
        "path_layout": "repo_root_relative",
        "baseline_note": "Verified commit from git rev-parse HEAD; paths match repo root for git apply.",
        "baseline_schema": "When git_available=true, baseline_kind='git_commit' and git_sha is the full 40-char HEAD commit. When git_available=false, baseline_kind='workspace_state', git_sha=null, and bundled files represent workspace state at built_at."
      }
      """.trimIndent()
    } else {
      """
      {
        "baseline_kind": "workspace_state",
        "git_available": false,
        "git_sha": null,
        "git_dirty": null,
        "uncommitted_changes_count": null,
        "built_at": "$builtAtIso",
        "app_version": "$appVersionStr",
        "path_layout": "repo_root_relative",
        "baseline_note": "No .git repository present in build environment; baselines reflect workspace state at built_at rather than a git commit SHA.",
        "baseline_schema": "When git_available=true, baseline_kind='git_commit' and git_sha is the full 40-char HEAD commit. When git_available=false, baseline_kind='workspace_state', git_sha=null, and bundled files represent workspace state at built_at."
      }
      """.trimIndent()
    }
    devsourceRoot.resolve("build-info.json").writeText(buildInfoJson, Charsets.UTF_8)

    val excludedBinaryExtensions = setOf(
      "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico",
      "ttf", "otf", "woff", "woff2",
      "so", "jar", "dex", "apk", "aab", "zip", "gz", "tar",
      "mp3", "wav", "ogg", "opus", "mp4", "webm", "pdf"
    )

    fun copyTextTree(sourceDir: File, targetDir: File) {
      if (!sourceDir.exists() || !sourceDir.isDirectory) return
      sourceDir.walkTopDown().forEach { src ->
        if (src.isFile) {
          val ext = src.extension.lowercase()
          if (ext in excludedBinaryExtensions) return@forEach
          val rel = src.relativeTo(sourceDir).path
          val dst = targetDir.resolve(rel)
          dst.parentFile?.mkdirs()
          src.copyTo(dst, overwrite = true)
        }
      }
    }

    // Single canonical repo-root-relative layout matching desktop `git apply` expectations (app/src/main/...)
    val appSrcMainDir = appProjectDirFile.resolve("src/main")
    copyTextTree(appSrcMainDir, devsourceRoot.resolve("app/src/main"))

    val repoRootConfigPaths = listOf(
      "build.gradle.kts",
      "settings.gradle.kts",
      "app/build.gradle.kts",
      "gradle/libs.versions.toml",
      "package.json",
      "vite.config.ts",
      "vite.config.js",
      "vite.config.mjs",
      "tauri.conf.json"
    )
    for (relPath in repoRootConfigPaths) {
      val srcFile = rootDirFile.resolve(relPath)
      if (srcFile.exists() && srcFile.isFile) {
        val targetFile = devsourceRoot.resolve(relPath)
        targetFile.parentFile?.mkdirs()
        srcFile.copyTo(targetFile, overwrite = true)
      }
    }

    rootDirFile.listFiles()?.forEach { f ->
      if (f.isFile) {
        val lower = f.name.lowercase()
        if (lower.startsWith("readme") || lower.startsWith("electron")) {
          f.copyTo(devsourceRoot.resolve(f.name), overwrite = true)
        }
      }
    }
  }
}

val bundleDevSourceAssets = tasks.register<BundleDevSourceAssetsTask>("bundleDevSourceAssets") {
  rootRepoDir.set(layout.projectDirectory.dir(".."))
  appModuleDir.set(layout.projectDirectory)
  appVersion.set(android.defaultConfig.versionName ?: "12.0")
  outputDir.set(layout.buildDirectory.dir("generated/devsource_assets"))
  outputs.upToDateWhen { false }
}

abstract class VerifyDebugApkDevSourceTask : DefaultTask() {
  @get:org.gradle.api.tasks.InputFile
  abstract val debugApkFile: RegularFileProperty

  @org.gradle.api.tasks.TaskAction
  fun verify() {
    val apk = debugApkFile.get().asFile
    if (!apk.exists()) {
      throw org.gradle.api.GradleException("T0-1 GATE FAILED: final debug APK not found at ${apk.absolutePath}")
    }
    ZipFile(apk).use { zip ->
      val buildInfoEntry = zip.getEntry("assets/devsource/build-info.json")
        ?: throw org.gradle.api.GradleException(
          "T0-1 GATE FAILED: ${apk.absolutePath} is missing required entry assets/devsource/build-info.json"
        )
      val buildInfoBytes = zip.getInputStream(buildInfoEntry).use { it.readBytes().toString(Charsets.UTF_8) }
      val requiredKeys = listOf(
        "\"baseline_kind\"",
        "\"git_available\"",
        "\"git_sha\"",
        "\"git_dirty\"",
        "\"built_at\"",
        "\"app_version\"",
        "\"path_layout\"",
        "\"baseline_note\"",
        "\"baseline_schema\""
      )
      val missingKeys = requiredKeys.filterNot { buildInfoBytes.contains(it) }
      if (missingKeys.isNotEmpty()) {
        throw org.gradle.api.GradleException(
          "T0-1 GATE FAILED: assets/devsource/build-info.json missing keys $missingKeys; content=$buildInfoBytes"
        )
      }
      if (buildInfoBytes.contains("\"workspace-head\"")) {
        throw org.gradle.api.GradleException(
          "T0-1 GATE FAILED: assets/devsource/build-info.json must not carry placeholder git_sha 'workspace-head'; content=$buildInfoBytes"
        )
      }
      var ktSourceCount = 0
      val duplicateLegacyEntries = mutableListOf<String>()
      val entries = zip.entries()
      while (entries.hasMoreElements()) {
        val name = entries.nextElement().name
        if (name.startsWith("assets/devsource/src/main/")) {
          duplicateLegacyEntries.add(name)
        }
        if (name.startsWith("assets/devsource/app/src/main/java/com/example/") && name.endsWith(".kt")) {
          ktSourceCount++
        }
      }
      if (duplicateLegacyEntries.isNotEmpty()) {
        throw org.gradle.api.GradleException(
          "T0-1 GATE FAILED: duplicate legacy devsource/src/main/ entries found (${duplicateLegacyEntries.size}); only canonical repo-root app/src/main/ is allowed"
        )
      }
      if (ktSourceCount == 0) {
        throw org.gradle.api.GradleException(
          "T0-1 GATE FAILED: ${apk.absolutePath} contains no Kotlin sources under assets/devsource/app/src/main/java/com/example/"
        )
      }
      logger.lifecycle("T0-1 GATE PASSED: ${apk.name} verified via ZipFile (canonical repo-root assets/devsource/app/src/main/ + build-info.json + $ktSourceCount Kotlin sources, 0 duplicates).")
    }
  }
}

val verifyDebugApkDevSource = tasks.register<VerifyDebugApkDevSourceTask>("verifyDebugApkDevSource") {
  debugApkFile.set(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
  outputs.upToDateWhen { false }
}

androidComponents {
  onVariants(selector().withBuildType("debug")) { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(
      bundleDevSourceAssets,
      BundleDevSourceAssetsTask::outputDir
    )
  }
}

tasks.matching { it.name == "assembleDebug" }.configureEach {
  finalizedBy(verifyDebugApkDevSource)
}

tasks.matching { it.name == "testDebugUnitTest" }.configureEach {
  dependsOn("assembleDebug")
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
