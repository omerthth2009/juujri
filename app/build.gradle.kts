import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.ByteArrayInputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
  alias(libs.plugins.firebase.crashlytics)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.wesal.messaging.wesalff549"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    fun loadPropertiesFile(file: File): Properties {
      val props = Properties()
      if (file.exists() && file.isFile) {
        file.inputStream().use { input -> props.load(input) }
      }
      return props
    }

    val trackedBackendProps = loadPropertiesFile(rootProject.file("backend-config.properties"))
    val localEnvProps = loadPropertiesFile(rootProject.file(".env"))

    fun resolveAuthoritativeBackendConfig(key: String): String {
      val trackedVal = trackedBackendProps.getProperty(key)?.trim().orEmpty()
      if (trackedVal.isEmpty()) {
        throw org.gradle.api.GradleException(
          "Authoritative $key is missing from backend-config.properties. " +
            "Restore backend-config.properties rather than overriding via .env or environment variables.",
        )
      }
      val envVal = System.getenv(key)?.trim().orEmpty()
      if (envVal.isNotEmpty() && envVal != trackedVal) {
        throw org.gradle.api.GradleException(
          "Conflicting environment variable override for $key detected ('$envVal'). " +
            "Remove $key from the environment / AI Studio Secrets; backend-config.properties is the single authoritative source.",
        )
      }
      val localVal = localEnvProps.getProperty(key)?.trim().orEmpty()
      if (localVal.isNotEmpty() && localVal != trackedVal) {
        throw org.gradle.api.GradleException(
          "Conflicting .env override for $key detected ('$localVal'). " +
            "Remove $key from .env; backend-config.properties is the single authoritative source.",
        )
      }
      return trackedVal
    }

    fun toBuildConfigString(value: String): String {
      val escaped = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
      return "\"$escaped\""
    }

    buildConfigField("String", "SUPABASE_URL", toBuildConfigString(resolveAuthoritativeBackendConfig("SUPABASE_URL")))
    buildConfigField("String", "SUPABASE_ANON_KEY", toBuildConfigString(resolveAuthoritativeBackendConfig("SUPABASE_ANON_KEY")))
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  val enableAbiSplits =
    project.findProperty("wesalAbiSplits")?.toString()?.toBooleanStrictOrNull() == true
  if (enableAbiSplits) {
    splits {
      abi {
        isEnable = true
        reset()
        include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        isUniversalApk = true
      }
    }
  }

  androidResources {
    localeFilters += listOf("ar", "en")
  }

  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
    resources {
      excludes += setOf(
        "META-INF/LICENSE*",
        "META-INF/NOTICE*",
        "META-INF/**/LICENSE.txt",
        "META-INF/DEPENDENCIES",
        "META-INF/AL2.0",
        "META-INF/LGPL2.1",
        "**/*.proto",
        "core/java_features_proto-descriptor-set.proto.bin",
      )
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      packaging {
        resources {
          excludes += "DebugProbesKt.bin"
        }
      }
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
      val localEnvForDebug = Properties().apply {
        val f = rootProject.file(".env")
        if (f.exists() && f.isFile) f.inputStream().use { load(it) }
      }
      val debugAppCheckToken = (
        System.getenv("FIREBASE_APPCHECK_DEBUG_TOKEN")?.trim().orEmpty()
          .ifEmpty { localEnvForDebug.getProperty("FIREBASE_APPCHECK_DEBUG_TOKEN")?.trim().orEmpty() }
      )
      val escapedDebugToken = debugAppCheckToken.replace("\\", "\\\\").replace("\"", "\\\"")
      buildConfigField("String", "FIREBASE_APPCHECK_DEBUG_TOKEN", "\"$escapedDebugToken\"")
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
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all { it.jvmArgs("-Xmx1536m") }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

composeCompiler {
  stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_stability.conf"))
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("SUPABASE_URL")
  ignoreList.add("SUPABASE_ANON_KEY")
}

googleServices {
  missingGoogleServicesStrategy = MissingGoogleServicesStrategy.ERROR
}

val validateBackendConfigTask = tasks.register("validateBackendConfig") {
  group = "verification"
  description = "Validates Firebase and Supabase backend configuration consistency across all authoritative sources."

  val rootDirPath = rootProject.projectDir.absolutePath
  val appDirPath = projectDir.absolutePath
  val configuredAppId = android.defaultConfig.applicationId.orEmpty()
  val envSupabaseUrlProvider = providers.environmentVariable("SUPABASE_URL")
  val envSupabaseAnonKeyProvider = providers.environmentVariable("SUPABASE_ANON_KEY")

  inputs.file(File(appDirPath, "google-services.json"))
  inputs.file(File(appDirPath, "src/main/res/values/firebase_applet_config.xml"))
  inputs.file(File(rootDirPath, "firebase.json"))
  inputs.file(File(rootDirPath, "backend-config.properties"))
  inputs.file(File(rootDirPath, "supabase/config.toml"))
  inputs.file(File(rootDirPath, "supabase/functions/media-gate/index.ts"))
  inputs.file(File(rootDirPath, "supabase/functions/turn-ice/index.ts"))
  inputs.file(File(rootDirPath, "gradle.properties"))
  inputs.property("configuredAppId", configuredAppId)

  doLast {
    val expectedFirebaseProjectId = "wesal-ff549"
    val expectedFirebaseProjectNumber = "88281940418"
    val expectedAndroidAppId = "1:88281940418:android:09cc7d6eff5f30b85f965b"
    val expectedPackageName = "com.wesal.messaging.wesalff549"
    val expectedWebClientId = "88281940418-s96d4im4tfvbt0am8tgjr333ohu6q3eu.apps.googleusercontent.com"
    val expectedDatabaseId = "(default)"
    val expectedSupabaseRef = "fdljfaohfwlqdcroxpen"
    val expectedSupabaseUrl = "https://fdljfaohfwlqdcroxpen.supabase.co"
    val expectedSupabasePublishableKey = "sb_publishable_HtPkF9lBmXfhqV1LhQH4cw_JLu61cFq"
    var activeDebugSha1: String? = null
    var activeDebugSha1Colon: String? = null
    var activeDebugSha256Colon: String? = null
    runCatching {
      val diskKeystore = File(rootDirPath, "debug.keystore")
      val base64Keystore = File(rootDirPath, "debug.keystore.base64")
      val ksBytes = when {
        diskKeystore.exists() -> diskKeystore.readBytes()
        base64Keystore.exists() -> Base64.getMimeDecoder().decode(base64Keystore.readText())
        else -> null
      }
      if (ksBytes != null) {
        val ks = KeyStore.getInstance("JKS").apply {
          load(ByteArrayInputStream(ksBytes), "android".toCharArray())
        }
        val cert = ks.getCertificate("androiddebugkey")
        if (cert != null) {
          val sha1Bytes = MessageDigest.getInstance("SHA-1").digest(cert.encoded)
          activeDebugSha1 = sha1Bytes.joinToString("") { b -> "%02x".format(b) }
          activeDebugSha1Colon = sha1Bytes.joinToString(":") { b -> "%02X".format(b) }
          activeDebugSha256Colon = MessageDigest.getInstance("SHA-256")
            .digest(cert.encoded)
            .joinToString(":") { b -> "%02X".format(b) }
        }
      }
    }

    val errors = mutableListOf<String>()
    val warnings = mutableListOf<String>()

    if (configuredAppId != expectedPackageName) {
      errors += "android.defaultConfig.applicationId is '$configuredAppId' (expected '$expectedPackageName')."
    }

    val gradlePropsFile = File(rootDirPath, "gradle.properties")
    if (gradlePropsFile.exists()) {
      val gp = Properties().apply { gradlePropsFile.inputStream().use { load(it) } }
      if (gp.getProperty("googleServices.missing.passthrough")?.trim()?.equals("true", ignoreCase = true) == true) {
        errors += "gradle.properties sets googleServices.missing.passthrough=true; must be false."
      }
    }

    val jsonSlurper = groovy.json.JsonSlurper()

    // 1. Validate app/google-services.json
    val googleServicesFile = File(appDirPath, "google-services.json")
    if (!googleServicesFile.exists()) {
      errors += "Missing authoritative Firebase config: ${googleServicesFile.absolutePath}"
    } else {
      @Suppress("UNCHECKED_CAST")
      val gsJson = jsonSlurper.parse(googleServicesFile) as? Map<String, Any?>
      if (gsJson == null) {
        errors += "Failed to parse app/google-services.json as JSON."
      } else {
        @Suppress("UNCHECKED_CAST")
        val projectInfo = gsJson["project_info"] as? Map<String, Any?> ?: emptyMap()
        val projectId = projectInfo["project_id"]?.toString().orEmpty()
        val projectNumber = projectInfo["project_number"]?.toString().orEmpty()
        if (projectId != expectedFirebaseProjectId) {
          errors += "google-services.json project_id='$projectId' (expected '$expectedFirebaseProjectId')."
        }
        if (projectNumber != expectedFirebaseProjectNumber) {
          errors += "google-services.json project_number='$projectNumber' (expected '$expectedFirebaseProjectNumber')."
        }

        @Suppress("UNCHECKED_CAST")
        val clients = gsJson["client"] as? List<Map<String, Any?>> ?: emptyList()
        val matchingClient = clients.firstOrNull { client ->
          @Suppress("UNCHECKED_CAST")
          val info = client["client_info"] as? Map<String, Any?> ?: emptyMap()
          @Suppress("UNCHECKED_CAST")
          val androidInfo = info["android_client_info"] as? Map<String, Any?> ?: emptyMap()
          androidInfo["package_name"]?.toString() == expectedPackageName
        }
        if (matchingClient == null) {
          errors += "google-services.json has no client entry for package '$expectedPackageName'."
        } else {
          @Suppress("UNCHECKED_CAST")
          val clientInfo = matchingClient["client_info"] as? Map<String, Any?> ?: emptyMap()
          val appId = clientInfo["mobilesdk_app_id"]?.toString().orEmpty()
          if (appId != expectedAndroidAppId) {
            errors += "google-services.json mobilesdk_app_id='$appId' (expected '$expectedAndroidAppId')."
          }
          @Suppress("UNCHECKED_CAST")
          val oauthClients = matchingClient["oauth_client"] as? List<Map<String, Any?>> ?: emptyList()
          val hasWebClient = oauthClients.any {
            (it["client_type"] as? Number)?.toInt() == 3 &&
              it["client_id"]?.toString() == expectedWebClientId
          }
          if (!hasWebClient) {
            errors += "google-services.json is missing Web OAuth client_type=3 with ID '$expectedWebClientId'."
          }
          val registeredSha1s = oauthClients
            .filter { entry ->
              (entry["client_type"] as? Number)?.toInt() == 1 &&
                (entry["android_info"] as? Map<String, Any?>)?.get("package_name")?.toString() == expectedPackageName
            }
            .mapNotNull { entry ->
              @Suppress("UNCHECKED_CAST")
              val ai = entry["android_info"] as? Map<String, Any?>
              ai?.get("certificate_hash")?.toString()?.replace(":", "")?.lowercase()
            }
          val expectedSha1 = activeDebugSha1
          when {
            expectedSha1 == null -> {
              errors += "Unable to read active debug keystore SHA-1 from debug.keystore or debug.keystore.base64."
            }
            expectedSha1 !in registeredSha1s -> {
              errors += "Active debug keystore SHA-1 ($activeDebugSha1Colon / SHA-256: $activeDebugSha256Colon) " +
                "is missing from app/google-services.json oauth_client[client_type=1] for package '$expectedPackageName' (found: $registeredSha1s)."
            }
          }
        }
      }
    }

    // 2. Validate firebase_applet_config.xml
    val appletConfigFile = File(appDirPath, "src/main/res/values/firebase_applet_config.xml")
    if (!appletConfigFile.exists()) {
      errors += "Missing Firebase database config: ${appletConfigFile.absolutePath}"
    } else {
      val xmlDoc = DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(appletConfigFile)
      val stringNodes = xmlDoc.getElementsByTagName("string")
      var foundDbId = ""
      for (i in 0 until stringNodes.length) {
        val node = stringNodes.item(i)
        val nameAttr = node.attributes?.getNamedItem("name")?.nodeValue
        if (nameAttr == "firestore_database_id") {
          foundDbId = node.textContent.orEmpty().trim()
        }
      }
      if (foundDbId != expectedDatabaseId) {
        errors += "firebase_applet_config.xml firestore_database_id='$foundDbId' (expected '$expectedDatabaseId')."
      }
    }

    // 3. Validate firebase.json
    val firebaseJsonFile = File(rootDirPath, "firebase.json")
    if (!firebaseJsonFile.exists()) {
      errors += "Missing root firebase.json."
    } else {
      @Suppress("UNCHECKED_CAST")
      val fbJson = jsonSlurper.parse(firebaseJsonFile) as? Map<String, Any?> ?: emptyMap()
      @Suppress("UNCHECKED_CAST")
      val firestoreEntries = fbJson["firestore"] as? List<Map<String, Any?>> ?: emptyList()
      val dbEntry = firestoreEntries.firstOrNull()?.get("database")?.toString().orEmpty()
      if (dbEntry != expectedDatabaseId) {
        errors += "firebase.json firestore[0].database='$dbEntry' (expected '$expectedDatabaseId')."
      }
    }

    // 4. Validate backend-config.properties and absence of conflicting overrides
    val backendPropsFile = File(rootDirPath, "backend-config.properties")
    if (!backendPropsFile.exists()) {
      errors += "Missing authoritative Supabase client config: ${backendPropsFile.absolutePath}"
    } else {
      val props = Properties().apply { backendPropsFile.inputStream().use { load(it) } }
      val url = props.getProperty("SUPABASE_URL")?.trim().orEmpty()
      val anonKey = props.getProperty("SUPABASE_ANON_KEY")?.trim().orEmpty()
      if (url != expectedSupabaseUrl) {
        errors += "backend-config.properties SUPABASE_URL='$url' (expected '$expectedSupabaseUrl')."
      }
      if (anonKey != expectedSupabasePublishableKey) {
        errors += "backend-config.properties SUPABASE_ANON_KEY does not match expected publishable key for $expectedSupabaseRef."
      }
      if (anonKey.contains("sb_secret_") || anonKey.contains("service_role")) {
        errors += "CRITICAL SECURITY VIOLATION: privileged secret detected inside client backend-config.properties."
      }

      val localEnvFile = File(rootDirPath, ".env")
      if (localEnvFile.exists()) {
        val localProps = Properties().apply { localEnvFile.inputStream().use { load(it) } }
        val localUrl = localProps.getProperty("SUPABASE_URL")?.trim().orEmpty()
        val localKey = localProps.getProperty("SUPABASE_ANON_KEY")?.trim().orEmpty()
        if (localUrl.isNotEmpty() && localUrl != expectedSupabaseUrl) {
          errors += ".env overrides SUPABASE_URL with '$localUrl' (expected '$expectedSupabaseUrl')."
        }
        if (localKey.isNotEmpty() && localKey != expectedSupabasePublishableKey) {
          errors += ".env overrides SUPABASE_ANON_KEY with non-authoritative value."
        }
        if (localKey.contains("sb_secret_") || localKey.contains("service_role")) {
          errors += "CRITICAL SECURITY VIOLATION: privileged Supabase secret found in .env."
        }
      }

      val envUrl = envSupabaseUrlProvider.getOrElse("").trim()
      val envKey = envSupabaseAnonKeyProvider.getOrElse("").trim()
      if (envUrl.isNotEmpty() && envUrl != expectedSupabaseUrl) {
        errors += "Environment variable SUPABASE_URL='$envUrl' conflicts with '$expectedSupabaseUrl'."
      }
      if (envKey.isNotEmpty() && envKey != expectedSupabasePublishableKey) {
        errors += "Environment variable SUPABASE_ANON_KEY conflicts with backend-config.properties."
      }
    }

    // 5. Validate supabase/config.toml & media-gate/index.ts
    val supabaseToml = File(rootDirPath, "supabase/config.toml")
    if (!supabaseToml.exists()) {
      errors += "Missing supabase/config.toml."
    } else {
      val tomlText = supabaseToml.readText()
      if (!Regex("""project_id\s*=\s*"$expectedSupabaseRef"""").containsMatchIn(tomlText)) {
        errors += "supabase/config.toml project_id does not match '$expectedSupabaseRef'."
      }
      if (!Regex("""\[functions\.media-gate\][\s\S]*?verify_jwt\s*=\s*false""").containsMatchIn(tomlText)) {
        errors += "supabase/config.toml must configure [functions.media-gate] with verify_jwt = false."
      }
      if (!Regex("""\[functions\.turn-ice\][\s\S]*?verify_jwt\s*=\s*false""").containsMatchIn(tomlText)) {
        errors += "supabase/config.toml must configure [functions.turn-ice] with verify_jwt = false."
      }
    }

    val mediaGateFile = File(rootDirPath, "supabase/functions/media-gate/index.ts")
    if (!mediaGateFile.exists()) {
      errors += "Missing supabase/functions/media-gate/index.ts."
    } else {
      val mgText = mediaGateFile.readText()
      if (!mgText.contains(expectedFirebaseProjectId) || !mgText.contains(expectedDatabaseId)) {
        errors += "supabase/functions/media-gate/index.ts must enforce Firebase project '$expectedFirebaseProjectId' and Firestore database '$expectedDatabaseId'."
      }
    }

    val turnIceFile = File(rootDirPath, "supabase/functions/turn-ice/index.ts")
    if (!turnIceFile.exists()) {
      errors += "Missing supabase/functions/turn-ice/index.ts."
    } else {
      val tiText = turnIceFile.readText()
      if (!tiText.contains(expectedFirebaseProjectId) || !tiText.contains(expectedDatabaseId)) {
        errors += "supabase/functions/turn-ice/index.ts must enforce Firebase project '$expectedFirebaseProjectId' and Firestore database '$expectedDatabaseId'."
      }
      if (!tiText.contains("CORS_HEADERS") || !tiText.contains("OPTIONS")) {
        errors += "supabase/functions/turn-ice/index.ts must support CORS OPTIONS preflight headers."
      }
    }

    warnings.forEach { logger.warn("[WesalBackendValidator][WARN] $it") }
    if (errors.isNotEmpty()) {
      throw org.gradle.api.GradleException(
        "Wesal backend configuration consistency check failed:\n" +
          errors.joinToString(separator = "\n") { " - $it" },
      )
    }
    logger.lifecycle(
      "[WesalBackendValidator] OK: Firebase=$expectedFirebaseProjectId ($expectedAndroidAppId), " +
        "Package=$expectedPackageName, Firestore=$expectedDatabaseId, Supabase=$expectedSupabaseRef.",
    )
  }
}

tasks.register("verifyCleanImport") {
  group = "verification"
  description = "Verifies clean GitHub import integrity and authoritative debug keystore readiness without requiring Base64 reconstruction."
  dependsOn(validateBackendConfigTask)

  val rootDirPath = rootProject.projectDir.absolutePath
  doLast {
    val debugKeystore = File(rootDirPath, "debug.keystore")
    if (!debugKeystore.exists() || debugKeystore.length() == 0L) {
      throw org.gradle.api.GradleException(
        "Missing or empty authoritative debug.keystore in repository root. Do not generate a replacement keystore.",
      )
    }
    val diskBytes = debugKeystore.readBytes()
    val ks = KeyStore.getInstance("JKS").apply {
      load(ByteArrayInputStream(diskBytes), "android".toCharArray())
    }
    val cert = ks.getCertificate("androiddebugkey")
      ?: throw org.gradle.api.GradleException("debug.keystore is missing alias 'androiddebugkey'.")
    val sha1 = MessageDigest.getInstance("SHA-1")
      .digest(cert.encoded)
      .joinToString("") { b -> "%02x".format(b) }
    val sha256 = MessageDigest.getInstance("SHA-256")
      .digest(cert.encoded)
      .joinToString(":") { b -> "%02X".format(b) }

    val expectedSha1 = "f48bf137eec135ef73809373935051d7fc132771"
    val expectedSha256 = "04:28:36:A4:DD:A1:38:80:C3:B7:B8:B3:83:F8:B2:ED:78:AE:BC:D9:5A:39:71:64:CF:CF:7F:5A:5C:D5:B1:FC"
    if (sha1 != expectedSha1 || sha256 != expectedSha256) {
      throw org.gradle.api.GradleException(
        "debug.keystore fingerprint mismatch (got SHA1=$sha1, SHA256=$sha256). Expected authoritative Wesal debug signing identity.",
      )
    }

    val base64Keystore = File(rootDirPath, "debug.keystore.base64")
    if (base64Keystore.exists() && base64Keystore.length() > 0L) {
      val decodedBytes = Base64.getMimeDecoder().decode(base64Keystore.readText())
      if (!diskBytes.contentEquals(decodedBytes)) {
        throw org.gradle.api.GradleException(
          "Optional debug.keystore.base64 exists on disk and differs from authoritative debug.keystore.",
        )
      }
    }

    logger.lifecycle("[WesalCleanImport] OK: debug.keystore verified (SHA1=$sha1, SHA256=$sha256).")
  }
}

tasks.configureEach {
  if (name == "preBuild" || (name.startsWith("process") && name.endsWith("GoogleServices"))) {
    dependsOn(validateBackendConfigTask)
  }
}

// Active dependencies only; unused libraries removed to keep configuration clean.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.camera.video)
  implementation(libs.androidx.compose.material.icons.core)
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
  implementation(libs.coil.compose)
  implementation(libs.lottie.compose)
  implementation(libs.haze)
  // Unused at runtime (Haze live blur disabled in WesalMaterialSystem); omit haze-materials from APK.
  // implementation(libs.haze.materials)
  implementation(libs.androidx.startup.runtime)
  implementation(libs.telephoto.zoomable.image.coil)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.exifinterface)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.crashlytics)
  implementation(libs.firebase.messaging)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.playintegrity)
  implementation(libs.firebase.appcheck.recaptcha)
  debugImplementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.stream.webrtc.android)
  implementation(libs.zxing.core)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.common)
  implementation(libs.okhttp)
  implementation(libs.play.services.location)
  implementation(libs.androidx.profileinstaller)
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
}
