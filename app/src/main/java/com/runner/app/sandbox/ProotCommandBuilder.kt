package com.runner.app.sandbox

import java.io.File

/**
 * Конфигурация запуска процесса PRoot на хосте Android.
 * Вынесена в чистый Kotlin без зависимостей от Android Context для unit-тестов.
 */
data class ProotLaunchConfig(
    val prootBinary: File,
    val loaderBinary: File,
    val nativeLibDir: File,
    val rootfsDir: File,
    val hostTmpDir: File,
    val hostShmDir: File,
    val prootTmpDir: File,
    val l2sDir: File,
    val request: SandboxExecRequest,
    val fakeProcBindings: List<Pair<File, String>> = emptyList(),
    val bindDevUrandomAsRandom: Boolean = true,
    val bindProcSelfFd: Boolean = true
)

/**
 * Сборщик аргументов и окружения для PRoot + Alpine Linux на Android 8-16.
 */
object ProotCommandBuilder {

    const val DEFAULT_GUEST_PATH =
        "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

    private val VALID_ENV_KEY_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    private val BLOCKED_GUEST_ENV_KEYS = setOf(
        "LD_PRELOAD",
        "LD_LIBRARY_PATH",
        "LD_AUDIT",
        "PROOT_LOADER",
        "PROOT_LOADER_32",
        "PROOT_TMP_DIR",
        "PROOT_L2S_DIR",
        "PROOT_NO_SECCOMP"
    )

    fun buildArgv(config: ProotLaunchConfig): List<String> {
        val args = mutableListOf<String>()
        args.add(config.prootBinary.absolutePath)

        // Завершаем всех потомков при выходе основного процесса, чтобы не копить зомби.
        args.add("--kill-on-exit")
        // Эмуляция hardlink через symlink (на Android SELinux запрещает link() на /data).
        args.add("--link2symlink")
        // Эмуляция System V IPC внутри песочницы.
        args.add("--sysvipc")
        // Корректная обработка lstat для длинных/относительных ссылок.
        args.add("-L")
        // Внутри песочницы агент работает как виртуальный root (нужно для apk add).
        args.add("--change-id=0:0")

        args.add("--rootfs=${config.rootfsDir.absolutePath}")
        val cwd = sanitizeGuestWorkingDir(config.request.workingDir)
        args.add("--cwd=$cwd")

        // Системные виртуальные ФС.
        args.add("--bind=/dev")
        args.add("--bind=/proc")
        args.add("--bind=/sys")

        if (config.bindDevUrandomAsRandom) {
            args.add("--bind=/dev/urandom:/dev/random")
        }
        if (config.bindProcSelfFd) {
            args.add("--bind=/proc/self/fd:/dev/fd")
            args.add("--bind=/proc/self/fd/0:/dev/stdin")
            args.add("--bind=/proc/self/fd/1:/dev/stdout")
            args.add("--bind=/proc/self/fd/2:/dev/stderr")
        }

        // Изолированные /tmp и /dev/shm внутри песочницы.
        args.add("--bind=${config.hostTmpDir.absolutePath}:/tmp")
        args.add("--bind=${config.hostShmDir.absolutePath}:/dev/shm")

        // Заглушки /proc/* для тех файлов, которые Android SELinux закрыл для untrusted_app.
        for ((hostStub, guestPath) in config.fakeProcBindings) {
            if (guestPath.startsWith("/proc/") && hostStub.isFile) {
                args.add("--bind=${hostStub.absolutePath}:$guestPath")
            }
        }

        // Дополнительные привязки (например, /workspace сессии на Этапе 1).
        for ((hostDir, guestPath) in config.request.extraBinds) {
            val cleanGuest = guestPath.trim()
            if (cleanGuest.startsWith("/") && !cleanGuest.contains('\u0000')) {
                args.add("--bind=${hostDir.absolutePath}:$cleanGuest")
            }
        }

        // Внутри гостевого Alpine запускаем /usr/bin/env -i, чтобы полностью очистить
        // окружение от хостовых переменных Android (LD_LIBRARY_PATH, CLASSPATH, PROOT_*).
        args.add("/usr/bin/env")
        args.add("-i")
        args.add("HOME=/root")
        args.add("USER=root")
        args.add("LOGNAME=root")
        args.add("TERM=xterm-256color")
        args.add("LANG=C.UTF-8")
        args.add("TMPDIR=/tmp")
        args.add("PATH=$DEFAULT_GUEST_PATH")

        for ((key, value) in config.request.extraEnv) {
            if (isSafeGuestEnvKey(key) && !value.contains('\u0000')) {
                args.add("$key=$value")
            }
        }

        args.add("/bin/sh")
        args.add("-c")
        args.add(config.request.command)
        return args
    }

    /**
     * Формирует переменные окружения для хостового процесса libproot.so.
     * Явно убирает LD_PRELOAD и переменные Termux, чтобы не мешать Bionic и PRoot.
     */
    fun buildHostEnv(
        config: ProotLaunchConfig,
        inheritedEnv: Map<String, String> = emptyMap()
    ): Map<String, String> {
        val env = LinkedHashMap<String, String>()
        for ((k, v) in inheritedEnv) {
            if (k == "LD_PRELOAD" || k.startsWith("TERMUX_") || k.startsWith("PROOT_")) {
                continue
            }
            env[k] = v
        }
        env["PROOT_LOADER"] = config.loaderBinary.absolutePath
        env["PROOT_TMP_DIR"] = config.prootTmpDir.absolutePath
        env["PROOT_L2S_DIR"] = config.l2sDir.absolutePath
        // Дублируем nativeLibraryDir в LD_LIBRARY_PATH вдобавок к DT_RUNPATH=$ORIGIN.
        // Внутрь гостевого процесса эта переменная не попадает из-за `/usr/bin/env -i`.
        env["LD_LIBRARY_PATH"] = config.nativeLibDir.absolutePath
        if (config.request.disableSeccomp) {
            env["PROOT_NO_SECCOMP"] = "1"
        }
        return env
    }

    fun isSafeGuestEnvKey(key: String): Boolean {
        if (!VALID_ENV_KEY_REGEX.matches(key)) return false
        if (key in BLOCKED_GUEST_ENV_KEYS) return false
        if (key.startsWith("PROOT_") || key.startsWith("LD_")) return false
        return true
    }

    fun sanitizeGuestWorkingDir(rawDir: String): String {
        val trimmed = rawDir.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("/") || trimmed.contains('\u0000')) {
            return "/root"
        }
        return trimmed
    }

    /**
     * Определяет, похоже ли падение PRoot на конфликт ядра с seccomp-ускорителем,
     * при котором стоит автоматически перепроверить запуск с PROOT_NO_SECCOMP=1.
     */
    fun looksLikeSeccompFailure(result: SandboxExecResult): Boolean {
        if (result.isSuccess) return false
        val combined = "${result.stderr}\n${result.stdout}\n${result.errorMessage.orEmpty()}"
            .lowercase()
        if (result.exitCode == 159 || result.exitCode == 139 || result.exitCode == 132) {
            return true
        }
        return combined.contains("seccomp") ||
            combined.contains("sigsys") ||
            combined.contains("proot_no_seccomp") ||
            combined.contains("bad system call")
    }
}
