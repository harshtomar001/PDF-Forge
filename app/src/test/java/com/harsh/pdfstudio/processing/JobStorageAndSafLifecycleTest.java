package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.List;

public class JobStorageAndSafLifecycleTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void isValidOutputFileRejectsMissingEmptyAndDirectories() throws Exception {
        assertFalse(JobOutputContract.isValidOutputFile(null));
        File dir = tempFolder.newFolder("dir");
        assertFalse(JobOutputContract.isValidOutputFile(dir));

        File missing = new File(tempFolder.getRoot(), "missing.pdf");
        assertFalse(JobOutputContract.isValidOutputFile(missing));

        File empty = tempFolder.newFile("empty.pdf");
        assertFalse(JobOutputContract.isValidOutputFile(empty));

        File nonEmpty = tempFolder.newFile("non_empty.pdf");
        try (FileOutputStream fos = new FileOutputStream(nonEmpty)) {
            fos.write(new byte[]{1, 2, 3});
        }
        assertTrue(JobOutputContract.isValidOutputFile(nonEmpty));
    }

    @Test
    public void cleanupTempPublishingFilesPreservesValidFinalPdfs() throws Exception {
        File dir = tempFolder.newFolder("job_out");
        File published = new File(dir, "final.pdf");
        File tempPub = new File(dir, JobOutputContract.TEMP_PUBLISHING_PREFIX + "final.pdf" + JobOutputContract.TEMP_PUBLISHING_SUFFIX);
        try (FileOutputStream fos = new FileOutputStream(published)) {
            fos.write(new byte[]{1});
        }
        try (FileOutputStream fos = new FileOutputStream(tempPub)) {
            fos.write(new byte[]{2});
        }

        JobOutputContract.cleanupTempPublishingFiles(dir);
        assertTrue(published.exists());
        assertFalse(tempPub.exists());
    }

    @Test
    public void inputReferenceJsonPreservesSafAndStagedMetadata() {
        List<JobInputReference> refs = Arrays.asList(
                new JobInputReference("content://saf/1", "doc1.pdf", true, null),
                new JobInputReference("content://temp/2", "doc2.pdf", false, "/data/user/0/app/files/job_inputs/j1/input_1.bin")
        );
        String json = JobInputReference.toJson(refs);
        List<JobInputReference> parsed = JobInputReference.fromJson(json);
        assertEquals(2, parsed.size());
        assertTrue(parsed.get(0).persistedSafPermission);
        assertEquals("content://saf/1", parsed.get(0).uriString);
        assertFalse(parsed.get(1).persistedSafPermission);
        assertEquals("/data/user/0/app/files/job_inputs/j1/input_1.bin", parsed.get(1).stagedFilePath);
        assertEquals(5, JobOutputContract.ReconciliationState.values().length);
        assertTrue(JobStorageLifecycleManager.DEFAULT_ORPHAN_AGE_MS >= 60_000L);
    }
}
