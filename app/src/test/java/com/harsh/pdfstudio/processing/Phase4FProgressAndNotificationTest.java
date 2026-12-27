package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class Phase4FProgressAndNotificationTest {

    @Test
    public void notificationIdsAndRequestCodesStayUniqueAcrossJobs() {
        int base1 = 10000;
        int base2 = 10002;
        assertNotEquals(PdfNotificationHelper.progressNotificationId(base1), PdfNotificationHelper.progressNotificationId(base2));
        assertNotEquals(PdfNotificationHelper.terminalNotificationId(base1), PdfNotificationHelper.terminalNotificationId(base2));
        assertNotEquals(PdfNotificationHelper.pendingIntentRequestCode(base1), PdfNotificationHelper.pendingIntentRequestCode(base2));
    }

    @Test
    public void resultExtraKeyIsDistinctFromWorkerInputKey() {
        assertNotEquals(PdfProcessingContract.KEY_JOB_ID, PdfProcessingContract.EXTRA_RESULT_JOB_ID);
        assertEquals("extra_result_job_id", PdfProcessingContract.EXTRA_RESULT_JOB_ID);
        assertTrue(PdfProcessingContract.MAX_TRANSIENT_RETRIES >= 1);
    }
}
