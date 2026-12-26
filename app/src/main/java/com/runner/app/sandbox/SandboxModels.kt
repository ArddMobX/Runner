package com.runner.app.sandbox

import java.io.File

/**
 * Структура изолированной рабочей директории одного чата (/workspace).
 */
data class SandboxWorkspaceLayout(
    val sessionId: String,
    val rootDir: File,
    val inputDir: File,
    val workDir: File,
    val outputDir: File,
    val tmpDir: File
)

/**
 * Файл, созданный или обновленный скриптом в /workspace/output/.
 */
data class SandboxArtifact(
    val relativePath: String,
    val absolutePath: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String
)

data class PythonExecRequest(
    val sessionId: String = "default",
    val code: String,
    val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
    val maxOutputChars: Int = DEFAULT_MAX_OUTPUT_CHARS,
    val extraEnv: Map<String, String> = emptyMap()
) {
    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 30
        const val MIN_TIMEOUT_SECONDS = 2
        const val MAX_TIMEOUT_SECONDS = 180
        const val DEFAULT_MAX_OUTPUT_CHARS = 64 * 1024
    }
}

data class PythonExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val durationMs: Long,
    val timedOut: Boolean = false,
    val truncated: Boolean = false,
    val workerRestarted: Boolean = false,
    val errorMessage: String? = null,
    val outputArtifacts: List<SandboxArtifact> = emptyList()
) {
    val isSuccess: Boolean
        get() = exitCode == 0 && !timedOut && errorMessage == null
}

data class PythonLibraryInfo(
    val name: String,
    val importName: String,
    val role: String,
    val available: Boolean,
    val version: String
)

data class PythonSandboxStatus(
    val ready: Boolean,
    val pythonVersion: String,
    val implementation: String,
    val machine: String,
    val mainPid: Int,
    val workerPid: Int,
    val packages: List<PythonLibraryInfo>,
    val workspaceCount: Int,
    val totalWorkspaceBytes: Long,
    val errorMessage: String? = null
)

data class PythonSelfTestStep(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val passed: Boolean,
    val detail: String,
    val durationMs: Long
)

data class PythonSelfTestReport(
    val passed: Boolean,
    val pythonVersion: String,
    val androidVersion: String,
    val mainPid: Int,
    val workerPidBefore: Int,
    val workerPidAfterTimeout: Int,
    val totalDurationMs: Long,
    val steps: List<PythonSelfTestStep>,
    val rawLog: String
)
