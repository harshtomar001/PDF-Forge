package com.harsh.pdfstudio.processing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ProcessingJobContractTest {

    @Test
    public void terminalStatusesAreImmutableAndNonTerminalAreMutable() {
        assertFalse(ProcessingJobEntity.isTerminalStatus(ProcessingJobEntity.STATUS_QUEUED));
        assertFalse(ProcessingJobEntity.isTerminalStatus(ProcessingJobEntity.STATUS_RUNNING));
        assertTrue(ProcessingJobEntity.isTerminalStatus(ProcessingJobEntity.STATUS_COMPLETED));
        assertTrue(ProcessingJobEntity.isTerminalStatus(ProcessingJobEntity.STATUS_FAILED));
        assertTrue(ProcessingJobEntity.isTerminalStatus(ProcessingJobEntity.STATUS_CANCELLED));
    }

    @Test
    public void inputReferenceJsonRoundTripPreservesMetadata() {
        List<JobInputReference> refs = Arrays.asList(
                new JobInputReference("content://doc/1", "first.pdf", true, null),
                new JobInputReference("content://doc/2", "second.pdf", false, "/data/user/0/app/files/job_inputs/j1/input_1.bin")
        );
        String json = JobInputReference.toJson(refs);
        List<JobInputReference> restored = JobInputReference.fromJson(json);

        assertEquals(2, restored.size());
        assertEquals("content://doc/1", restored.get(0).uriString);
        assertEquals("first.pdf", restored.get(0).displayName);
        assertTrue(restored.get(0).persistedSafPermission);
        assertFalse(restored.get(1).persistedSafPermission);
        assertEquals("/data/user/0/app/files/job_inputs/j1/input_1.bin", restored.get(1).stagedFilePath);
    }

    @Test
    public void invalidInputReferenceJsonReturnsEmptyListSafely() {
        assertTrue(JobInputReference.fromJson(null).isEmpty());
        assertTrue(JobInputReference.fromJson("").isEmpty());
        assertTrue(JobInputReference.fromJson("{not-a-json-array").isEmpty());
    }
}
