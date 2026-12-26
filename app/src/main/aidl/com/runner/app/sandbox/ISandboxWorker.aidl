package com.runner.app.sandbox;

/**
 * Внутренний IPC-контракт между основным процессом Runner и изолированным процессом :sandbox.
 */
interface ISandboxWorker {
    // Возвращает Linux PID процесса :sandbox для принудительного сброса при таймауте.
    int getPid() = 1;

    // Возвращает JSON с версией Python и статусом встроенных библиотек.
    String getRuntimeInfoJson() = 2;

    // Выполняет Python-скрипт в рабочем каталоге сессии.
    // Запрос и ответ передаются в формате JSON.
    String executeJson(String requestJson) = 3;
}
