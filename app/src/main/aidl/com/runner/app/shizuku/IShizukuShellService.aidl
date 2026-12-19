package com.runner.app.shizuku;

interface IShizukuShellService {
    // Фиксированный код транзакции, которым Shizuku-сервер останавливает UserService.
    void destroy() = 16777114;

    // Выполняет shell-команду с правами Shizuku (ADB shell uid=2000 или root uid=0).
    // Возвращает сериализованный результат (код выхода, флаги, stdout+stderr).
    String execCommand(String taskId, String command, int timeoutSeconds) = 1;

    // Прерывает активную команду по taskId (если пользователь нажал «Стоп»).
    void cancelTask(String taskId) = 2;

    // Возвращает текущий UID процесса UserService (2000 = ADB, 0 = root).
    int getUid() = 3;
}
