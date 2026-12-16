package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.harsh.pdfstudio.utils.AppExecutors;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class AppExecutorsTest {

    @Test
    public void sharedPools_areDistinctAndActive() {
        assertNotSame(AppExecutors.diskIo(), AppExecutors.cpu());
        assertNotSame(AppExecutors.networkIo(), AppExecutors.cpu());
        assertFalse(AppExecutors.diskIo().isShutdown());
        assertFalse(AppExecutors.networkIo().isShutdown());
        assertFalse(AppExecutors.cpu().isShutdown());
    }

    @Test
    public void boundedPool_capsActiveThreadsUnderBurstWorkload() throws Exception {
        ThreadPoolExecutor pool = AppExecutors.createBoundedPool("test-cap-", 2, 2, 16);
        int taskCount = 16;
        CountDownLatch gate = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(taskCount);
        AtomicInteger active = new AtomicInteger(0);
        AtomicInteger maxObserved = new AtomicInteger(0);

        try {
            for (int i = 0; i < taskCount; i++) {
                pool.execute(() -> {
                    int now = active.incrementAndGet();
                    maxObserved.accumulateAndGet(now, Math::max);
                    try {
                        gate.await(2, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                    } finally {
                        active.decrementAndGet();
                        done.countDown();
                    }
                });
                if (i == 1) {
                    gate.countDown();
                }
            }
            assertTrue(done.await(5, TimeUnit.SECONDS));
            assertTrue("Pool exceeded max 2 threads: " + pool.getLargestPoolSize(),
                    pool.getLargestPoolSize() <= 2);
            assertTrue("Active workers exceeded 2: " + maxObserved.get(),
                    maxObserved.get() <= 2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void boundedPool_handlesRejectionDeterministicallyWhenSaturated() throws Exception {
        ThreadPoolExecutor abortPool = AppExecutors.createBoundedPool(
                "test-abort-", 1, 1, 1, new ThreadPoolExecutor.AbortPolicy()
        );
        CountDownLatch blocker = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        try {
            abortPool.execute(() -> {
                started.countDown();
                try {
                    blocker.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
            });
            assertTrue(started.await(2, TimeUnit.SECONDS));
            // 1 active + 1 queued -> 3rd submission must reject deterministically
            abortPool.execute(() -> {});
            try {
                abortPool.execute(() -> {});
                fail("Expected RejectedExecutionException when queue and pool are full");
            } catch (RejectedExecutionException expected) {
                // expected
            }
        } finally {
            blocker.countDown();
            abortPool.shutdownNow();
        }
    }

    @Test
    public void mainThreadSafePolicy_offloadsMainThreadRejectionsAndRunsBackgroundOnCaller() {
        AtomicInteger overflowCount = new AtomicInteger(0);
        AtomicInteger callerCount = new AtomicInteger(0);

        java.util.concurrent.ThreadPoolExecutor dummyPool = AppExecutors.createBoundedPool("dummy-", 1, 1, 1);
        try {
            java.util.concurrent.RejectedExecutionHandler mainPolicy =
                    AppExecutors.mainThreadSafePolicy(r -> {
                        overflowCount.incrementAndGet();
                        r.run();
                    }, () -> true);
            mainPolicy.rejectedExecution(callerCount::incrementAndGet, dummyPool);
            assertEquals(1, overflowCount.get());
            assertEquals(1, callerCount.get());

            java.util.concurrent.RejectedExecutionHandler bgPolicy =
                    AppExecutors.mainThreadSafePolicy(r -> overflowCount.incrementAndGet(), () -> false);
            bgPolicy.rejectedExecution(callerCount::incrementAndGet, dummyPool);
            assertEquals(1, overflowCount.get());
            assertEquals(2, callerCount.get());
        } finally {
            dummyPool.shutdownNow();
        }
    }
}
