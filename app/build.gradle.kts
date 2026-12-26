import com.android.build.gradle.internal.api.BaseVariantOutputImpl
import java.io.File
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
    id("com.chaquo.python")
}

// ---------------------------------------------------------------------------
// Подпись release-сборки.
//
// Каждое значение берётся одним из двух способов:
//   1) RUNNER_ХХХ            — обычное свойство Gradle (локально, gradle.properties);
//   2) RUNNER_ХХХ_FILE       — путь к файлу со значением (в CI, где пароли
//                              передаются файлами: значение с обратным слешем,
//                              двоеточием или переводом строки сломало бы
//                              разбор файла свойств).
//
// Про окружение: в CI нужен префикс ORG_GRADLE_PROJECT_. Свои переменные с
// префиксом RUNNER_ использовать нельзя — GitHub Actions его резервирует, и
// переменная до шага не доходит. Именно на этом сборка падала: ключ
// расшифровывался, а Gradle его не видел и считал подпись ненастроенной.
//
// Секреты среды release-signing (Settings -> Environments):
//   KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD
// ---------------------------------------------------------------------------
// Значения подписи берутся из файла свойств, путь к которому передаётся как
// -PsigningPropertiesFile. Так значения НЕ проходят через командную строку:
// GitHub подставляет секрет прямо в текст команды, и символы вроде кавычки,
// обратного слеша или $ ломают разбор строки шеллом — из-за этого пароль
// доходил до сборки, но не до SigningConfig.
//
// Для локальной сборки работает и обычный gradle.properties, и переменные
// окружения с префиксом ORG_GRADLE_PROJECT_.
val signingProps = Properties().apply {
    val path = findProperty("signingPropertiesFile")?.toString()
    if (!path.isNullOrBlank()) {
        val f = File(path)
        if (f.exists()) f.bufferedReader(Charsets.UTF_8).use { load(it) }
        else println("::warning::Файл свойств подписи не найден: $path")
    }
}

// Приводим путь к каноническому виду. В CI он собирается склейкой путей с
// разными разделителями, и полагаться на то, что File.exists() разберёт такую
// строку, не стоит — именно на этом проверка hasSigningConfig давала false,
// блок signingConfigs пропускался, и AGP потом падал с отсутствующим
// keyPassword, хотя пароли были на месте.
fun normalizePath(raw: String): String = raw.trim()
    .replace('\\', '/')
    .replace(Regex("/+"), "/")

fun secretValue(name: String): String {
    // Приоритет: файл свойств → свойство Gradle (gradle.properties, -P, env).
    val fromFile = signingProps.getProperty(name)?.trim()
    if (!fromFile.isNullOrBlank()) {
        return if (name.endsWith("PATH")) normalizePath(fromFile) else fromFile
    }
    val direct = findProperty(name)?.toString()?.trim()
    if (!direct.isNullOrBlank()) {
        return if (name.endsWith("PATH")) normalizePath(direct) else direct
    }
    val file = findProperty("${name}_FILE")?.toString() ?: return ""
    if (file.isBlank()) return ""
    val f = File(file)
    return if (f.exists()) f.readText().trim() else ""
}

val keystorePath: String = secretValue("RUNNER_KEYSTORE_PATH")
val keystorePassword: String = secretValue("RUNNER_KEYSTORE_PASSWORD")
val keyAlias: String = secretValue("RUNNER_KEY_ALIAS")
val keyPassword: String = secretValue("RUNNER_KEY_PASSWORD")
val hasSigningConfig = keystorePath.isNotBlank() &&
        keystorePassword.isNotBlank() &&
        keyAlias.isNotBlank() &&
        keyPassword.isNotBlank() &&
        File(keystorePath).exists()

android {
    namespace = "com.runner.app"
    // 35 (Android 15). AGP 8.13.2 поддерживает и 36, но поднимать сразу два
    // уровня рискованно: у каждого свои изменения поведения, а проверить
    // на устройстве сразу два не получится.
    compileSdk = 35

    defaultConfig {
        applicationId = "com.runner.app"
        minSdk = 26
        targetSdk = 35
        // Номера версий приходят из CI, чтобы каждый релиз был новее предыдущего.
        // Локально берутся значения по умолчанию.
        versionCode = (findProperty("runnerVersionCode") as? String)?.toIntOrNull() ?: 1
        versionName = (findProperty("runnerVersionName") as? String) ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ndk {
            // Chaquopy с Python 3.12+ поддерживает 64-битные ABI.
            // По умолчанию включаем arm64-v8a для компактного APK;
            // для эмулятора x86_64 можно передать -PrunnerIncludeX86_64=true.
            abiFilters += listOf("arm64-v8a")
            if ((findProperty("runnerIncludeX86_64") as? String)?.equals("true", ignoreCase = true) == true) {
                abiFilters += "x86_64"
            }
        }
    }

    signingConfigs {
        if (hasSigningConfig) {
            // ВАЖНО: присваивание через переменную, а не в блочной форме.
            //
            // `create("release") { this.keyAlias = ...; this.keyPassword = ... }`
            // молча терял эти два значения: storePassword доходил до объекта AGP,
            // а keyAlias и keyPassword оставались null, и packageRelease падал с
            // «SigningConfig release is missing required property keyPassword».
            // Проверено чтением объекта сразу после создания. В форме
            // `val cfg = create(...)` с последующими присваиваниями доходят все три.
            val cfg = create("release")
            cfg.storeFile = File(keystorePath)
            cfg.storePassword = keystorePassword
            cfg.keyAlias = keyAlias
            cfg.keyPassword = keyPassword
            // v1 обязателен для Android 8 (minSdk 26), v2/v3 — для новых.
            cfg.enableV1Signing = true
            cfg.enableV2Signing = true
            cfg.enableV3Signing = true
        }
    }

    buildTypes {
        release {
            // R8 выключен сознательно: релиз с подписью выходит впервые, и
            // ломать его минификацией в том же шаге — способ не понять, что
            // именно сломалось. Включать отдельным коммитом и проверять на устройстве.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasSigningConfig) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        aidl = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

chaquopy {
    defaultConfig {
        // Python 3.12 совпадает с системным Python на Ubuntu 24.04 (CI и локальная сборка).
        version = "3.12"
        pip {
            // Базовый набор «из коробки» для графиков, изображений, Excel, PDF и разбора данных.
            install("pillow")
            install("matplotlib")
            install("openpyxl")
            install("pypdf")
            install("beautifulsoup4")
            install("requests")
            install("pyyaml")
            install("tabulate")
        }
    }
}

// Неподписанный release ставить на устройство нельзя, и молча собирать его
// нельзя тем более: без этой проверки assembleRelease на машине без ключа
// выдаёт APK, который выглядит готовым, но никуда не устанавливается.
//
// Отладочная запись в .ci/signing-debug.txt убрана: она помогла найти причину
// (присваивание в блочной форме молча теряло keyAlias и keyPassword), но в
// рабочей сборке файловых побочек быть не должно.
fun signingDiagnostics(): String = buildString {
    append("keyPath=").append(keystorePath.ifBlank { "<пусто>" })
    append(" keyFileExists=").append(File(keystorePath).exists())
    append(" storePassLen=").append(keystorePassword.length)
    append(" keyPassLen=").append(keyPassword.length)
    append(" keyAliasLen=").append(keyAlias.length)
    append(" hasSigningConfig=").append(hasSigningConfig)
}

gradle.taskGraph.whenReady {
    // Именно задачи сборки APK, а не любая с «Release» в имени.
    val wantsRelease = allTasks.any { it.name == "assembleRelease" || it.name == "packageRelease" }
    if (wantsRelease) {
        // Все секреты (включая alias) показываются только длиной, чтобы не утекали в build.log.
        println("::notice::Подпись release: ${signingDiagnostics()}")
    }
    if (wantsRelease && !hasSigningConfig) {
        // Отчёт по каждому условию отдельно: иначе непонятно, что именно
        // не сошлось — путь, пароль или сам файл ключа.
        val report = buildString {
            appendLine("RUNNER_KEYSTORE_PATH    = '${keystorePath.ifBlank { "<пусто>" }}'")
            appendLine("  файл существует       : ${keystorePath.isNotBlank() && File(keystorePath).exists()}")
            appendLine("RUNNER_KEYSTORE_PASSWORD: ${if (keystorePassword.isBlank()) "ПУСТО" else "задан (" + keystorePassword.length + " симв.)"}")
            appendLine("RUNNER_KEY_ALIAS        : ${if (keyAlias.isBlank()) "ПУСТО" else "задан (" + keyAlias.length + " симв.)"}")
            appendLine("RUNNER_KEY_PASSWORD     : ${if (keyPassword.isBlank()) "ПУСТО" else "задан (" + keyPassword.length + " симв.)"}")
            append("рабочий каталог         : ${project.projectDir}")
        }
        throw GradleException(
            "Сборка release запрошена, но ключ подписи не настроен.\n" +
                    "Что видно сборке:\n$report\n" +
                    "В CI свойства приходят как ORG_GRADLE_PROJECT_RUNNER_* " +
                    "(префикс RUNNER_ в переменных GitHub Actions зарезервирован " +
                    "и до шага не доходит).\n" +
                    "Локально их можно положить в ~/.gradle/gradle.properties.\n" +
                    "Для обычной разработки используйте assembleDebug."
        )
    }
}

// Базовое имя архивов: Runner-*.apk / Runner-*.aab.
// Полное имя с версией задаётся ниже через applicationVariants.
base {
    archivesName.set("Runner")
}

// Переименование APK в Runner-<versionName>-<buildType>.apk.
//
// Почему legacy-путь, хотя он и устарел. Публичной замены в androidComponents
// нет: у BuiltArtifact в gradle-api есть только геттер getOutputFile(), а у
// VariantOutput свойства outputFileName нет вовсе — проверено разбором байткода
// gradle-api 8.4.2 и 8.13.2. Класс BaseVariantOutputImpl жив и в 8.13.2
// (com/android/build/gradle/internal/api/BaseVariantOutputImpl), поэтому способ
// доживает до конца линейки 8.x.
//
// ВАЖНО для будущего апгрейда на AGP 9: там legacy-путь удалён, и этот блок
// нужно заменить на трансформацию артефактов (BuiltArtifactsTransformation)
// либо отказаться от переименования и разбирать фактическое имя из
// outputs/apk (например, в generateApkSha256 ниже). Молчаливой поломки тут
// быть не должно: исчезнувший класс — это ошибка компиляции, а не тихая смена имени.
android.applicationVariants.all {
    val buildTypeName = buildType.name
    val variantVersion = versionName ?: "1.0"
    outputs.all {
        (this as BaseVariantOutputImpl).outputFileName =
            "Runner-${variantVersion}-${buildTypeName}.apk"
    }
}

// Генерация <имя>.apk.sha256 после сборки (формат как у sha256sum: "<hash>  <filename>").
tasks.register("generateApkSha256") {
    group = "build"
    description = "Генерирует .sha256 для каждого APK в build/outputs/apk"
    mustRunAfter("assembleDebug", "assembleRelease", "assemble")
    doLast {
        val outputsDir = layout.buildDirectory.dir("outputs/apk").get().asFile
        val apks = outputsDir.walkTopDown().filter { it.isFile && it.extension == "apk" }.toList()
        check(apks.isNotEmpty()) { "APK не найдены в $outputsDir" }
        apks.forEach { apk ->
            val digest = MessageDigest.getInstance("SHA-256")
            apk.inputStream().use { input ->
                val buf = ByteArray(8192)
                var n: Int
                while (input.read(buf).also { n = it } != -1) {
                    digest.update(buf, 0, n)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            val shaFile = File(apk.parentFile, "${apk.name}.sha256")
            shaFile.writeText("$hash  ${apk.name}\n")
            logger.lifecycle("SHA-256: ${apk.name} -> ${shaFile.name}")
        }
    }
}

// Чтобы ./gradlew assembleDebug / assembleRelease сразу давали и .sha256.
tasks.matching { it.name == "assembleDebug" || it.name == "assembleRelease" }.configureEach {
    finalizedBy("generateApkSha256")
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.activity:activity-compose:1.9.0")
    // 2025.02.00 (Compose 1.7.8): включает фикс NPE в CursorAnchorInfoController (b/313010266)
    // при сворачивании Activity с активным фокусом BasicTextField на Android 14–16.
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // Иконки: Material Symbols Rounded лежат локально в res/drawable/ic_ms_*.xml.
    // material-icons-extended больше не нужен: Google его снял с поддержки,
    // а нам нужны только ~65 иконок, а не 2000+.
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")

    // OkHttp 4.x for Groq API
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Jsoup: разбор HTML для чтения веб-страниц агентом.
    implementation("org.jsoup:jsoup:1.18.3")

    // Zip4j for archive operations
    implementation("net.lingala.zip4j:zip4j:2.11.5")

    // PDF: извлечение текста для вложений. Лёгкая Android-версия PDFBox.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")

    // Room — история чатов
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // DataStore — настройки темы и приложения
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // MaterialKolor — генерация Material Design 3 ColorScheme из seed-цветов через Google Material Color Utilities
    implementation("com.materialkolor:material-kolor:1.7.1")

    // Shizuku Binder API: прямой запуск системных команд (ADB/Root) через UserService без Termux
    val shizukuVersion = "13.1.5"
    implementation("dev.rikka.shizuku:api:$shizukuVersion")
    implementation("dev.rikka.shizuku:provider:$shizukuVersion")

    // Testing
    testImplementation("junit:junit:4.13.2")

    // Debugging Compose
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
