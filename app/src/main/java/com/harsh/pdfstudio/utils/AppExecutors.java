package com.harsh.pdfstudio.utils;

import android.os.Looper;

import androidx.annotation.VisibleForTesting;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Application-owned bounded executors separating CPU/rendering work from
 * blocking disk I/O and network I/O. Individual Activities/Fragments/Adapters
 * must never call shutdown() on these shared pools.
 */
public final class AppExecutors {

    public static final int DISK_CORE_POOL_SIZE = 2;
    public static final int DISK_MAX_POOL_SIZE = 4;
    public static final int DISK_QUEUE_CAPACITY = 64;

    public static final int NETWORK_CORE_POOL_SIZE = 2;
    public static final int NETWORK_MAX_POOL_SIZE = 4;
    public static final int NETWORK_QUEUE_CAPACITY = 32;

    public static final int CPU_POOL_SIZE = Math.max(
            2,
            Math.min(4, Runtime.getRuntime().availableProcessors())
    );
    public static final int CPU_QUEUE_CAPACITY = 32;

    @VisibleForTesting
    public interface MainThreadChecker {
        boolean isMainThread();
    }

    private static final ExecutorService OVERFLOW_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "pdfstudio-overflow");
        t.setDaemon(true);
        return t;
    });

    private static final MainThreadChecker ANDROID_MAIN_CHECKER = () -> {
        try {
            Looper main = Looper.getMainLooper();
            return main != null && Looper.myLooper() == main;
        } catch (Throwable ignored) {
            // Local JVM unit tests without mocked Looper
            return false;
        }
    };

    private static final ThreadPoolExecutor DISK_IO = createBoundedPool(
            "pdfstudio-disk-",
            DISK_CORE_POOL_SIZE,
            DISK_MAX_POOL_SIZE,
            DISK_QUEUE_CAPACITY
    );

    private static final ThreadPoolExecutor NETWORK_IO = createBoundedPool(
            "pdfstudio-net-",
            NETWORK_CORE_POOL_SIZE,
            NETWORK_MAX_POOL_SIZE,
            NETWORK_QUEUE_CAPACITY
    );

    private static final ThreadPoolExecutor CPU = createBoundedPool(
            "pdfstudio-cpu-",
            CPU_POOL_SIZE,
            CPU_POOL_SIZE,
            CPU_QUEUE_CAPACITY
    );

    private AppExecutors() {
    }

    public static ExecutorService diskIo() {
        return DISK_IO;
    }

    public static ExecutorService networkIo() {
        return NETWORK_IO;
    }

    public static ExecutorService cpu() {
        return CPU;
    }

    public static ThreadPoolExecutor createBoundedPool(
            String threadPrefix,
            int corePoolSize,
            int maxPoolSize,
            int queueCapacity
    ) {
        return createBoundedPool(
                threadPrefix,
                corePoolSize,
                maxPoolSize,
                queueCapacity,
                mainThreadSafePolicy(OVERFLOW_EXECUTOR, ANDROID_MAIN_CHECKER)
        );
    }

    @VisibleForTesting
    public static RejectedExecutionHandler mainThreadSafePolicy(
            Executor overflowFallback,
            MainThreadChecker mainThreadChecker
    ) {
        return (runnable, executor) -> {
            if (executor.isShutdown()) {
                return;
            }
            if (mainThreadChecker.isMainThread()) {
                overflowFallback.execute(runnable);
            } else {
                runnable.run();
            }
        };
    }

    public static ThreadPoolExecutor createBoundedPool(
            String threadPrefix,
            int corePoolSize,
            int maxPoolSize,
            int queueCapacity,
            RejectedExecutionHandler rejectionHandler
    ) {
        BlockingQueue<Runnable> queue = new ArrayBlockingQueue<>(Math.max(1, queueCapacity));
        AtomicInteger threadCounter = new AtomicInteger(1);
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, threadPrefix + threadCounter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                Math.max(1, corePoolSize),
                Math.max(corePoolSize, maxPoolSize),
                30L,
                TimeUnit.SECONDS,
                queue,
                factory,
                rejectionHandler
        );
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
}
