package com.harsh.pdfstudio.model;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModel;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingManager;
import com.harsh.pdfstudio.renderer.MergePdfRenderer;
import com.harsh.pdfstudio.ui.MergePdfActivity;
import com.harsh.pdfstudio.ui.MergePdfActivity.MergePdfState;
import com.harsh.pdfstudio.ui.MergePdfActivity.PageMargin;
import com.harsh.pdfstudio.ui.MergePdfActivity.PageSizeMode;
import com.harsh.pdfstudio.useCase.MergePdfUseCase;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.Event;
import com.harsh.pdfstudio.utils.File_Size;
import com.vertlix.utils.file.GetFileName;
import com.vertlix.utils.pdf.Page_Count;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class MergePdfViewModel extends ViewModel {

    private final MutableLiveData<List<MergePdfItem>> pdfs = new MutableLiveData<>(new ArrayList<>());

    private final MutableLiveData<MergePdfState> state = new MutableLiveData<>(MergePdfState.IDLE);
    private final MutableLiveData<String> progressText = new MutableLiveData<>();

    private final MutableLiveData<PageSizeMode> pageSizeMode = new MutableLiveData<>(PageSizeMode.ORIGINAL);

    private final MutableLiveData<PageMargin> pageMargin = new MutableLiveData<>(PageMargin.NONE);

    private final MutableLiveData<MergePdfOptions> mergePdfOptions =
            new MutableLiveData<>(
                    new MergePdfOptions(
                            PageSizeMode.ORIGINAL ,
                            PageMargin.NONE)
            );

    private final MutableLiveData<Event<FileItem>> result = new MutableLiveData<>();

    private final MutableLiveData<Event<MergePdfErrorItem>> error = new MutableLiveData<>();


    private final MutableLiveData<FileItem> mergeResult = new MutableLiveData<>();

    public LiveData<FileItem> getMergeResult() {

        return mergeResult;

    }

    private final MutableLiveData<MergePdfErrorItem> mergeError = new MutableLiveData<>();

    public LiveData<MergePdfErrorItem> getMergeError() {

        return mergeError;

    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final MergePdfUseCase mergePdfUseCase;


    public MergePdfViewModel(
            MergePdfUseCase mergePdfUseCase
    ) {
        this.mergePdfUseCase = mergePdfUseCase;
    }


    private boolean initializedFromSettings = false;

    public void applyDefaultSettingsIfUnset(Context context) {
        if (initializedFromSettings || context == null) {
            return;
        }
        initializedFromSettings = true;
        com.harsh.pdfstudio.managers.SettingsManager settings =
                new com.harsh.pdfstudio.managers.SettingsManager(context);
        PageSizeMode mappedSize = mapPageSize(settings.getDefaultPageSize());
        PageMargin mappedMargin = mapPageMargin(settings.getDefaultMargin());
        pageSizeMode.setValue(mappedSize);
        pageMargin.setValue(mappedMargin);
        mergePdfOptions.setValue(new MergePdfOptions(mappedSize, mappedMargin));
    }

    public static PageSizeMode mapPageSize(
            com.harsh.pdfstudio.managers.SettingsManager.PageSize size
    ) {
        if (size == null) return PageSizeMode.ORIGINAL;
        switch (size) {
            case A4:
                return PageSizeMode.A4;
            case A3:
                return PageSizeMode.A3;
            case LETTER:
                return PageSizeMode.LETTER;
            case LEGAL:
                return PageSizeMode.LEGAL;
            case ORIGINAL:
            default:
                return PageSizeMode.ORIGINAL;
        }
    }

    public static PageMargin mapPageMargin(
            com.harsh.pdfstudio.managers.SettingsManager.PageMargin margin
    ) {
        if (margin == null) return PageMargin.NONE;
        switch (margin) {
            case SMALL:
                return PageMargin.SMALL;
            case MEDIUM:
                return PageMargin.MEDIUM;
            case LARGE:
                return PageMargin.LARGE;
            case NONE:
            default:
                return PageMargin.NONE;
        }
    }

    public LiveData<List<MergePdfItem>> getPdfs() {
        return pdfs;
    }

    public LiveData<MergePdfState> getState() {
        return state;
    }

    public LiveData<String> getProgressText() {
        return progressText;
    }


    public LiveData<Event<FileItem>> getResultEvent() {

        return result;

    }

    public LiveData<Event<MergePdfErrorItem>> getErrorEvent() {

        return error;

    }

    public LiveData<MergePdfOptions> getMergePdfOptions(){

        return mergePdfOptions;

    }

    public void setPageSizeMode(PageSizeMode pageSizeMode){

        this.pageSizeMode.setValue(pageSizeMode);

        mergePdfOptions.setValue(
                new MergePdfOptions(
                        this.pageSizeMode.getValue() ,
                        pageMargin.getValue()
                )
        );

    }

    public void setPageMargin(PageMargin pageMargin){

        this.pageMargin.setValue(pageMargin);

        mergePdfOptions.setValue(new MergePdfOptions(pageSizeMode.getValue() , pageMargin));

    }


    public void addPdf(MergePdfItem item) {

        List<MergePdfItem> current = pdfs.getValue();

        ArrayList<MergePdfItem> updated =
                current == null
                        ? new ArrayList<>()
                        : new ArrayList<>(current);

        updated.add(item);

        pdfs.setValue(updated);
    }


    public void removePdf(MergePdfItem item) {

        List<MergePdfItem> current = pdfs.getValue();

        if (current == null) {
            return;
        }

        ArrayList<MergePdfItem> updated =
                new ArrayList<>(current);

        updated.removeIf(
                pdf -> pdf.getId().equals(item.getId())
        );

        pdfs.setValue(updated);
    }

    public void clearPdfs() {
        pdfs.setValue(new ArrayList<>());
    }


    public void swapPDFS( int fromPosition, int toPosition ) {

        List<MergePdfItem> current =
                pdfs.getValue();

        if (current == null) {
            return;
        }

        if (fromPosition < 0 ||
                toPosition < 0 ||
                fromPosition >= current.size() ||
                toPosition >= current.size()) {
            return;
        }

        ArrayList<MergePdfItem> updated =
                new ArrayList<>(current);

        MergePdfItem item =
                updated.remove(fromPosition);

        updated.add(toPosition, item);

        pdfs.setValue(updated);
    }


    public void merge(Context context, MergePdfOptions options) {

        List<MergePdfItem> current = pdfs.getValue();

        if (current == null || current.isEmpty()) {

            error.postValue(

                    new Event<>(
                            new MergePdfErrorItem(
                                    null,
                                    MergePdfRenderer.MergeErrorType.UNKNOWN,
                                    "Please select at least one PDF"
                            ))
            );


            state.setValue(
                    MergePdfState.ERROR
            );

            return;
        }

        Context safeAppCtx = context.getApplicationContext();
        detachJobObserver();
        mergeResult.setValue(null);
        result.setValue(null);
        mergeError.setValue(null);
        error.setValue(null);

        currentInputFileCount = current.size();
        progressText.setValue("Preparing " + currentInputFileCount + " PDF files...");
        state.setValue(MergePdfState.MERGING);

        List<Uri> uris = new ArrayList<>(current.size());
        List<String> names = new ArrayList<>(current.size());
        for (MergePdfItem item : current) {
            uris.add(item.getUri());
            names.add(item.getName());
        }

        MergePdfOptions resolvedOpts = options != null
                ? options
                : new MergePdfOptions(PageSizeMode.ORIGINAL, PageMargin.NONE);
        JSONObject opts = new JSONObject();
        try {
            opts.put("pageSizeMode", resolvedOpts.getPageSizeMode().name());
            opts.put("margin", resolvedOpts.getMargin().name());
            opts.put("outputFileName", com.harsh.pdfstudio.utils.GenerateName.generateUniqueName("merged_"));
        } catch (Exception ignored) {
        }

        String enqueuedJobId = PdfProcessingManager.getInstance(safeAppCtx).enqueueHeavyJobWithStagingAsync(
                PdfProcessingContract.OP_MERGE,
                uris,
                names,
                opts.toString(),
                new PdfProcessingManager.EnqueueCallback() {
                    @Override
                    public void onEnqueued(@androidx.annotation.NonNull String jobId) {
                        if (jobId.equals(activeJobId)) {
                            observeJob(safeAppCtx, jobId);
                        }
                    }

                    @Override
                    public void onError(@androidx.annotation.NonNull Throwable t) {
                        MergePdfErrorItem mergePdfItemError = new MergePdfErrorItem(
                                null,
                                MergePdfRenderer.MergeErrorType.UNKNOWN,
                                "Unable to merge PDFs"
                        );
                        error.postValue(new Event<>(mergePdfItemError));
                        state.postValue(MergePdfState.ERROR);
                        mergeError.postValue(mergePdfItemError);
                    }
                }
        );
        activeJobId = enqueuedJobId;
        observeJob(safeAppCtx, enqueuedJobId);
    }

    private final Map<String, LiveData<ProcessingJobEntity>> activeJobLiveDatas = new HashMap<>();
    private final Map<String, Observer<ProcessingJobEntity>> activeJobObservers = new HashMap<>();
    private String activeJobId;
    private int currentInputFileCount = 0;

    public String getCurrentOperationJobId() {
        return activeJobId;
    }

    public void openJobById(Context context, String jobId) {
        if (context == null || jobId == null || jobId.trim().isEmpty()) return;
        Context safeAppCtx = context.getApplicationContext();
        detachJobObserver();
        mergeResult.setValue(null);
        result.setValue(null);
        mergeError.setValue(null);
        error.setValue(null);
        activeJobId = jobId;
        observeJob(safeAppCtx, jobId);
    }

    public void cancelCurrentJob(Context context) {
        if (context == null || activeJobId == null) return;
        String toCancel = activeJobId;
        activeJobId = null;
        detachJobObserver(toCancel);
        PdfProcessingManager.getInstance(context.getApplicationContext()).cancelJob(toCancel);
        state.setValue(MergePdfState.IDLE);
        progressText.setValue(null);
    }

    private void observeJob(Context safeAppCtx, String jobId) {
        if (activeJobObservers.containsKey(jobId)) {
            return;
        }
        activeJobId = jobId;
        LiveData<ProcessingJobEntity> liveData = ProcessingJobRepository.getInstance(safeAppCtx).observeById(jobId);
        Observer<ProcessingJobEntity> observer = job -> {
            if (job == null || !jobId.equals(activeJobId)) return;
            String status = job.getStatus();
            if (ProcessingJobEntity.STATUS_QUEUED.equals(status)
                    || ProcessingJobEntity.STATUS_RUNNING.equals(status)) {
                state.postValue(MergePdfState.MERGING);
                if (job.getTotalPages() > 0) {
                    progressText.postValue(
                            job.getPagesDone() == 0
                                    ? safeAppCtx.getString(R.string._0_d_pages_processed, job.getTotalPages())
                                    : safeAppCtx.getString(R.string.d_d_pages_processed, job.getPagesDone(), job.getTotalPages())
                    );
                } else {
                    progressText.postValue(currentInputFileCount > 0
                            ? "Preparing " + currentInputFileCount + " PDF files..."
                            : "Preparing PDF files...");
                }
                return;
            }

            detachJobObserver(jobId);

            if (ProcessingJobEntity.STATUS_COMPLETED.equals(status) && job.getOutputReference() != null) {
                Uri outUri = Uri.parse(job.getOutputReference());
                AppExecutors.diskIo().execute(() -> {
                    String name = GetFileName.getFileName(safeAppCtx, outUri);
                    long size = File_Size.getFileSize(safeAppCtx, outUri);
                    int pages = job.getTotalPages() > 0
                            ? job.getTotalPages()
                            : Page_Count.getPdfPageCount(safeAppCtx, outUri);
                    FileItem fileItem = new FileItem(name, outUri, size, pages);
                    result.postValue(new Event<>(fileItem));
                    mergeResult.postValue(fileItem);
                    state.postValue(MergePdfState.SUCCESS);
                });
            } else if (ProcessingJobEntity.STATUS_CANCELLED.equals(status)) {
                state.postValue(MergePdfState.IDLE);
            } else if (ProcessingJobEntity.STATUS_FAILED.equals(status)) {
                MergePdfErrorItem mergePdfErrorItem = new MergePdfErrorItem(
                        null,
                        mapErrorType(job.getErrorCode()),
                        job.getErrorMessage() != null ? job.getErrorMessage() : "Unable to merge PDFs"
                );
                error.postValue(new Event<>(mergePdfErrorItem));
                state.postValue(MergePdfState.ERROR);
                mergeError.postValue(mergePdfErrorItem);
            }
        };
        activeJobLiveDatas.put(jobId, liveData);
        activeJobObservers.put(jobId, observer);
        liveData.observeForever(observer);
    }

    private static MergePdfRenderer.MergeErrorType mapErrorType(String errorCode) {
        if (errorCode == null) {
            return MergePdfRenderer.MergeErrorType.UNKNOWN;
        }
        switch (errorCode) {
            case PdfProcessingContract.ERR_OOM:
                return MergePdfRenderer.MergeErrorType.OUT_OF_MEMORY;
            case PdfProcessingContract.ERR_PASSWORD_PROTECTED:
                return MergePdfRenderer.MergeErrorType.PASSWORD_PROTECTED;
            case PdfProcessingContract.ERR_INVALID_INPUT:
            case PdfProcessingContract.ERR_REVOKED_URI:
                return MergePdfRenderer.MergeErrorType.INPUT_FILE_READ_ERROR;
            case PdfProcessingContract.ERR_STORAGE:
                return MergePdfRenderer.MergeErrorType.OUTPUT_CREATION_ERROR;
            case PdfProcessingContract.ERR_CORRUPT_PDF:
                return MergePdfRenderer.MergeErrorType.CORRUPTED_PDF;
            default:
                return MergePdfRenderer.MergeErrorType.UNKNOWN;
        }
    }

    private void detachJobObserver(String jobId) {
        LiveData<ProcessingJobEntity> liveData = activeJobLiveDatas.remove(jobId);
        Observer<ProcessingJobEntity> observer = activeJobObservers.remove(jobId);
        if (liveData != null && observer != null) {
            liveData.removeObserver(observer);
        }
    }

    private void detachJobObserver() {
        for (Map.Entry<String, LiveData<ProcessingJobEntity>> entry : activeJobLiveDatas.entrySet()) {
            Observer<ProcessingJobEntity> observer = activeJobObservers.get(entry.getKey());
            if (observer != null) {
                entry.getValue().removeObserver(observer);
            }
        }
        activeJobLiveDatas.clear();
        activeJobObservers.clear();
    }


    public void clearAllData(){
        detachJobObserver();
        activeJobId = null;
        currentInputFileCount = 0;

        pdfs.setValue(new ArrayList<>());

        state.setValue(MergePdfState.IDLE);
        progressText.setValue(null);

        setPageSizeMode(PageSizeMode.ORIGINAL);
        setPageMargin(PageMargin.NONE);

        mergeResult.setValue(null);
        result.setValue(null);
        mergeError.setValue(null);
        error.setValue(null);
    }


    @Override
    protected void onCleared() {

        super.onCleared();
        detachJobObserver();
        executor.shutdownNow();
    }

}