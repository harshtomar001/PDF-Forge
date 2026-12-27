package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PdfNotificationThrottleTest {

    @Test
    public void notificationIdsDoNotCollideAcrossDistinctJobs() {
        int p1 = PdfNotificationHelper.progressNotificationId(10000);
        int t1 = PdfNotificationHelper.terminalNotificationId(10000);
        int p2 = PdfNotificationHelper.progressNotificationId(10002);
        int t2 = PdfNotificationHelper.terminalNotificationId(10002);

        assertNotEquals(p1, t1);
        assertNotEquals(p1, p2);
        assertNotEquals(t1, t2);
        assertEquals(10000, p1);
        assertEquals(10001, t1);
        assertEquals(10002, p2);
        assertEquals(10003, t2);
    }

    @Test
    public void pendingIntentRequestCodesDoNotCollideAcrossDistinctJobs() {
        int rc1 = PdfNotificationHelper.pendingIntentRequestCode(10000);
        int rc2 = PdfNotificationHelper.pendingIntentRequestCode(10002);
        assertNotEquals(rc1, rc2);
    }

    @Test
    public void progressThrottleRejectsBackwardsProgressAndCoalescesSmallDeltas() {
        assertFalse(PdfNotificationHelper.shouldDispatchProgressUpdate(50, 40, 1000L, 2000L));
        assertFalse(PdfNotificationHelper.shouldDispatchProgressUpdate(20, 22, 1000L, 1100L));
        assertTrue(PdfNotificationHelper.shouldDispatchProgressUpdate(20, 25, 1000L, 1050L));
        assertTrue(PdfNotificationHelper.shouldDispatchProgressUpdate(20, 21, 1000L, 1500L));
        assertTrue(PdfNotificationHelper.shouldDispatchProgressUpdate(99, 100, 1000L, 1010L));
    }

    @Test
    public void operationTitlesMapAllSupportedOperations() {
        assertEquals("Merging PDFs", PdfNotificationHelper.getOperationTitle(PdfProcessingContract.OP_MERGE));
        assertEquals("Compressing PDF", PdfNotificationHelper.getOperationTitle(PdfProcessingContract.OP_COMPRESS));
        assertEquals("Rotating PDF", PdfNotificationHelper.getOperationTitle(PdfProcessingContract.OP_ROTATE));
        assertEquals("Reversing PDF", PdfNotificationHelper.getOperationTitle(PdfProcessingContract.OP_REVERSE));
        assertEquals("Splitting PDF", PdfNotificationHelper.getOperationTitle(PdfProcessingContract.OP_SPLIT));
        assertEquals("Extracting Images", PdfNotificationHelper.getOperationTitle(PdfProcessingContract.OP_EXTRACT_IMAGES));
        assertEquals("Creating PDF", PdfNotificationHelper.getOperationTitle(PdfProcessingContract.OP_IMAGE_TO_PDF));
    }
}
