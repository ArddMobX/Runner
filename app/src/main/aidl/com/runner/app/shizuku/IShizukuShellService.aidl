package com.runner.app.shizuku;

import android.view.Surface;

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

    // Создаёт виртуальный дисплей в привилегированном процессе Shizuku (uid=2000/0).
    // Возвращает displayId (>= 1) или -1 при ошибке.
    int createVirtualDisplay(int width, int height, int densityDpi, in Surface surface) = 4;

    // Переключает Surface активного виртуального дисплея (например, для PiP-превью).
    void setVirtualDisplaySurface(in Surface surface) = 5;

    // Освобождает активный виртуальный дисплей.
    void destroyVirtualDisplay() = 6;

    // Возвращает displayId активного виртуального дисплея или -1.
    int getVirtualDisplayId() = 7;
}
