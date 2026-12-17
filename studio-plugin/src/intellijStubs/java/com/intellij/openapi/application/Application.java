package com.intellij.openapi.application;

import java.util.concurrent.Future;

public interface Application {
    Future<?> executeOnPooledThread(Runnable runnable);

    void invokeLater(Runnable runnable);
}
