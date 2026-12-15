package com.harsh.pdfstudio.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.harsh.pdfstudio.data.local.PdfForgeDatabase;
import com.harsh.pdfstudio.data.repository.HistoryRepository;
import com.harsh.pdfstudio.model.RecentFileItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class HistoryRepositoryIsolationInstrumentedTest {

    private static final long TIMEOUT_SECONDS = 5L;

    private Context context;
    private PdfForgeDatabase testDatabase;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @After
    public void tearDown() {
        if (HistoryRepository.isTestInstanceActive()) {
            HistoryRepository.resetForTests();
        }
        if (testDatabase != null && testDatabase.isOpen()) {
            testDatabase.close();
        }
    }

    @Test
    public void productionSingleton_cannotBeResetViaResetForTests() {
        HistoryRepository prod = HistoryRepository.getInstance(context);
        try {
            HistoryRepository.resetForTests();
            fail("Expected IllegalStateException when attempting to reset production HistoryRepository");
        } catch (IllegalStateException expected) {
            assertSame(prod, HistoryRepository.getInstance(context));
        }
    }

    @Test
    public void testRepository_isolatesFromProductionSingletonAndRestoresSafelyOnReset() throws Exception {
        HistoryRepository prod = HistoryRepository.getInstance(context);

        testDatabase = PdfForgeDatabase.createInMemoryForTest(context);
        HistoryRepository.initializeForTests(context, testDatabase);
        HistoryRepository testRepo = HistoryRepository.getInstance(context);
        assertNotSame(prod, testRepo);

        CountDownLatch saveLatch = new CountDownLatch(1);
        AtomicReference<Throwable> errRef = new AtomicReference<>();
        testRepo.saveRecentFile(
                new RecentFileItem("isolated.pdf", "10 KB", "2026-12-16", 1, "content://test/isolated.pdf"),
                new HistoryRepository.ResultCallback<Long>() {
                    @Override
                    public void onSuccess(Long result) {
                        saveLatch.countDown();
                    }

                    @Override
                    public void onError(Exception exception) {
                        errRef.set(exception);
                        saveLatch.countDown();
                    }
                }
        );
        assertTrue(saveLatch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        if (errRef.get() != null) {
            throw new AssertionError("Isolated save failed", errRef.get());
        }
        assertEquals(1, testDatabase.recentFileDao().getRecordCount());

        HistoryRepository.resetForTests();
        assertSame(prod, HistoryRepository.getInstance(context));
    }

    @Test
    public void repeatedSetupAndTeardown_afterProductionInit_doesNotLeakOrFail() {
        HistoryRepository prod = HistoryRepository.getInstance(context);
        for (int i = 0; i < 3; i++) {
            PdfForgeDatabase db = PdfForgeDatabase.createInMemoryForTest(context);
            HistoryRepository.initializeForTests(context, db);
            assertNotSame(prod, HistoryRepository.getInstance(context));
            HistoryRepository.resetForTests();
            assertSame(prod, HistoryRepository.getInstance(context));
        }
    }
}
