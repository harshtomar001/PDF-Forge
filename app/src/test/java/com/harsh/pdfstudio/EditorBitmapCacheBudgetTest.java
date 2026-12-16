package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.utils.EditorBitmapCacheBudget;

import org.junit.Test;

public class EditorBitmapCacheBudgetTest {

    @Test
    public void computePartition_enforcesAggregateBudgetAndBoundsAcrossHeapSizes() {
        long[] heapSizesMb = new long[]{16L, 64L, 256L, 512L, 2048L};
        for (long heapMb : heapSizesMb) {
            EditorBitmapCacheBudget.Partition p =
                    EditorBitmapCacheBudget.computePartition(heapMb * 1024L * 1024L);

            assertTrue(p.aggregateBudgetKb >= EditorBitmapCacheBudget.MIN_AGGREGATE_BUDGET_KB);
            assertTrue(p.aggregateBudgetKb <= EditorBitmapCacheBudget.MAX_AGGREGATE_BUDGET_KB);
            assertEquals(p.aggregateBudgetKb, p.totalConfiguredKb());
            assertTrue(p.editorOriginalKb > p.adapterThumbnailKb);
            assertEquals(p.editorOriginalKb, p.editorModifiedKb);
            assertTrue(p.adapterModifiedLegacyKb >= 1);
        }
    }

    @Test
    public void computePartition_reducesLegacyFiftyPercentBudget() {
        long heapBytes = 512L * 1024L * 1024L;
        int legacyCombinedKb = (int) ((heapBytes / 1024L) / 8L) * 4;
        EditorBitmapCacheBudget.Partition p = EditorBitmapCacheBudget.computePartition(heapBytes);

        assertTrue("Aggregate budget should be strictly smaller than legacy 50% heap",
                p.totalConfiguredKb() < legacyCombinedKb);
    }
}
