package com.intellij.openapi.application;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

public final class ApplicationManager {
    private static final Application APPLICATION = new StubApplication();

    private ApplicationManager() {
    }

    public static Application getApplication() {
        return APPLICATION;
    }

    private static final class StubApplication implements Application {
        @Override
        public Future<?> executeOnPooledThread(Runnable runnable) {
            runnable.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void invokeLater(Runnable runnable) {
            runnable.run();
        }
    }
}
