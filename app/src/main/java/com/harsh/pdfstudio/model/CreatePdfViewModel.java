package com.harsh.pdfstudio.model;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModel;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.data.local.entity.ProcessingJobEntity;
import com.harsh.pdfstudio.data.repository.ProcessingJobRepository;
import com.harsh.pdfstudio.processing.PdfProcessingContract;
import com.harsh.pdfstudio.processing.PdfProcessingManager;
import com.harsh.pdfstudio.utils.AppExecutors;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.Event;
import com.harsh.pdfstudio.utils.GenerateName;
import com.harsh.pdfstudio.utils.GetFirstPage;
import com.vertlix.utils.file.GetFileName;
import com.vertlix.utils.pdf.Page_Count;

import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CreatePdfViewModel extends ViewModel {

    private final MutableLiveData<List<Uri>> imageList = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    private final MutableLiveData<String> progressText = new MutableLiveData<>();
    private final MutableLiveData<Event<FileItem>> pdfResultEvent = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> errorEvent = new MutableLiveData<>();
    private final MutableLiveData<FileItem> lastOutput = new MutableLiveData<>(); // persistent, for open/share/download
    private final MutableLiveData<Bitmap> pdfThumbnail = new MutableLiveData<>();
    private final Map<String, LiveData<ProcessingJobEntity>> activeJobLiveDatas = new HashMap<>();
    private final Map<String, Observer<ProcessingJobEntity>> activeJobObservers = new HashMap<>();
    private String activeJobId;

    public void openJobById(Context appContext, String jobId) {
        if (appContext == null || jobId == null || jobId.trim().isEmpty()) return;
        Context safeAppCtx = appContext.getApplicationContext();
        detachJobObserver();
        lastOutput.setValue(null);
        pdfResultEvent.setValue(null);
        errorEvent.setValue(null);
        activeJobId = jobId;
        observeJob(safeAppCtx, jobId);
    }

    public void cancelCurrentJob(Context appContext) {
        if (appContext == null || activeJobId == null) return;
        String toCancel = activeJobId;
        activeJobId = null;
        detachJobObserver(toCancel);
        PdfProcessingManager.getInstance(appContext.getApplicationContext()).cancelJob(toCancel);
        isLoading.setValue(false);
    }
    private final MutableLiveData<GeneratePDF.PageSizeOption> pageSize =
            new MutableLiveData<>(GeneratePDF.PageSizeOption.ORIGINAL);
    private final MutableLiveData<GeneratePDF.PageMarginOption> pageMargin =
            new MutableLiveData<>(GeneratePDF.PageMarginOption.NONE);
    private final MutableLiveData<GeneratePDF.QualityOption> qualityOption =
            new MutableLiveData<>(GeneratePDF.QualityOption.BALANCED);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public LiveData<List<Uri>> getImageList() { return imageList; }
    public LiveData<Boolean> getIsLoading() { return isLoading; }
    public LiveData<String> getProgressText() { return progressText; }
    public LiveData<Event<FileItem>> getPdfResultEvent() { return pdfResultEvent; }
    public LiveData<Event<String>> getErrorEvent() { return errorEvent; }
    public LiveData<FileItem> getLastOutput() { return lastOutput; }
    public LiveData<Bitmap> getPdfThumbnail() { return pdfThumbnail; }
    public LiveData<GeneratePDF.PageSizeOption> getPageSize() { return pageSize; }
    public LiveData<GeneratePDF.PageMarginOption> getPageMargin() { return pageMargin; }
    public LiveData<GeneratePDF.QualityOption> getQualityOption() { return qualityOption; }

    private boolean initializedFromSettings = false;

    public void applyDefaultSettingsIfUnset(Context context) {
        if (initializedFromSettings || context == null) {
            return;
        }
        initializedFromSettings = true;
        com.harsh.pdfstudio.managers.SettingsManager settings =
                new com.harsh.pdfstudio.managers.SettingsManager(context);
        pageSize.setValue(mapPageSize(settings.getDefaultPageSize()));
        pageMargin.setValue(mapPageMargin(settings.getDefaultMargin()));
    }

    public static GeneratePDF.PageSizeOption mapPageSize(
            com.harsh.pdfstudio.managers.SettingsManager.PageSize size
    ) {
        if (size == null) return GeneratePDF.PageSizeOption.ORIGINAL;
        switch (size) {
            case A4:
            case A3:
                return GeneratePDF.PageSizeOption.A4;
            case LETTER:
            case LEGAL:
                return GeneratePDF.PageSizeOption.LETTER;
            case ORIGINAL:
            default:
                return GeneratePDF.PageSizeOption.ORIGINAL;
        }
    }

    public static GeneratePDF.PageMarginOption mapPageMargin(
            com.harsh.pdfstudio.managers.SettingsManager.PageMargin margin
    ) {
        if (margin == null) return GeneratePDF.PageMarginOption.NONE;
        switch (margin) {
            case SMALL:
                return GeneratePDF.PageMarginOption.SMALL;
            case MEDIUM:
            case LARGE:
                return GeneratePDF.PageMarginOption.LARGE;
            case NONE:
            default:
                return GeneratePDF.PageMarginOption.NONE;
        }
    }

    public void setPageSize(GeneratePDF.PageSizeOption option) {
        pageSize.setValue(option != null ? option : GeneratePDF.PageSizeOption.ORIGINAL);
    }

    public void setPageMargin(GeneratePDF.PageMarginOption option) {
        pageMargin.setValue(option != null ? option : GeneratePDF.PageMarginOption.NONE);
    }

    public void setQualityOption(GeneratePDF.QualityOption option) {
        qualityOption.setValue(option != null ? option : GeneratePDF.QualityOption.BALANCED);
    }

    public void moveImage(int fromPos, int toPos) {
        List<Uri> current = new ArrayList<>(
                imageList.getValue() != null ? imageList.getValue() : new ArrayList<>()
        );
        if (fromPos < 0 || toPos < 0 || fromPos >= current.size() || toPos >= current.size() || fromPos == toPos) {
            return;
        }
        Uri item = current.remove(fromPos);
        current.add(toPos, item);
        imageList.setValue(current);
    }

    public void addImages(List<Uri> uris) {

        if (uris == null || uris.isEmpty()) return;

        List<Uri> current = new ArrayList<>(

                imageList.getValue() != null ? imageList.getValue() : new ArrayList<>()

        );
        current.addAll(uris);

        imageList.setValue(current);
    }

    public void restoreImagesIfEmpty(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        List<Uri> existing = imageList.getValue();
        if (existing == null || existing.isEmpty()) {
            imageList.setValue(new ArrayList<>(uris));
        }
    }

    public void removeImage(Uri uri) {

        List<Uri> current = new ArrayList<>(
                imageList.getValue() != null ? imageList.getValue() : new ArrayList<>()
        );
        current.remove(uri);
        imageList.setValue(current);

    }

    public void clearAll() {

        imageList.setValue(new ArrayList<>());
        lastOutput.setValue(null);
        pdfThumbnail.setValue(null);

    }

    public void generatePdf(Context appContext) {

        List<Uri> images = imageList.getValue();

        if (images == null || images.isEmpty()) return;

        Context safeAppCtx = appContext.getApplicationContext();
        detachJobObserver();
        lastOutput.setValue(null);
        pdfResultEvent.setValue(null);
        errorEvent.setValue(null);
        String fileName = GenerateName.generateUniqueName("PDF_");

        int totalPages = images.size();
        progressText.setValue(safeAppCtx.getString(R.string._0_d_pages_processed, totalPages));
        isLoading.setValue(true);
        GeneratePDF.PageSizeOption selectedSize = pageSize.getValue();
        GeneratePDF.PageMarginOption selectedMargin = pageMargin.getValue();
        GeneratePDF.QualityOption selectedQuality = qualityOption.getValue();

        JSONObject opts = new JSONObject();
        try {
            opts.put("outputFileName", fileName);
            opts.put("pageSize", (selectedSize != null ? selectedSize : GeneratePDF.PageSizeOption.ORIGINAL).name());
            opts.put("pageMargin", (selectedMargin != null ? selectedMargin : GeneratePDF.PageMarginOption.NONE).name());
            opts.put("quality", (selectedQuality != null ? selectedQuality : GeneratePDF.QualityOption.BALANCED).name());
        } catch (Exception ignored) {
        }

        List<String> names = new ArrayList<>(images.size());
        for (int i = 0; i < images.size(); i++) {
            names.add("image_" + (i + 1));
        }

        String enqueuedJobId = PdfProcessingManager.getInstance(safeAppCtx).enqueueHeavyJobWithStagingAsync(
                PdfProcessingContract.OP_IMAGE_TO_PDF,
                new ArrayList<>(images),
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
                    public void onError(@androidx.annotation.NonNull Throwable error) {
                        errorEvent.postValue(new Event<>(error.getMessage()));
                        isLoading.postValue(false);
                    }
                }
        );
        activeJobId = enqueuedJobId;
        observeJob(safeAppCtx, enqueuedJobId);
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
                isLoading.postValue(true);
                if (job.getTotalPages() > 0) {
                    progressText.postValue(
                            job.getPagesDone() == 0
                                    ? safeAppCtx.getString(R.string._0_d_pages_processed, job.getTotalPages())
                                    : safeAppCtx.getString(R.string.d_d_pages_processed, job.getPagesDone(), job.getTotalPages())
                    );
                }
                return;
            }

            if (jobId.equals(activeJobId)) {
                activeJobId = null;
            }
            detachJobObserver(jobId);

            if (ProcessingJobEntity.STATUS_COMPLETED.equals(status) && job.getOutputReference() != null) {
                Uri pdfUri = Uri.parse(job.getOutputReference());
                AppExecutors.diskIo().execute(() -> {
                    String name = GetFileName.getFileName(safeAppCtx, pdfUri);
                    long size = File_Size.getFileSize(safeAppCtx, pdfUri);
                    int pages = job.getTotalPages() > 0
                            ? job.getTotalPages()
                            : Page_Count.getPdfPageCount(safeAppCtx, pdfUri);
                    SimpleDateFormat formatter = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault());
                    String date = formatter.format(new Date());
                    FileItem result = new FileItem(name, pdfUri, size, pages);
                    result.setDate(date);
                    lastOutput.postValue(result);
                    pdfResultEvent.postValue(new Event<>(result));
                    isLoading.postValue(false);
                    generatePdfPreview(safeAppCtx, pdfUri);
                });
            } else {
                isLoading.postValue(false);
                if (ProcessingJobEntity.STATUS_FAILED.equals(status)) {
                    errorEvent.postValue(new Event<>(job.getErrorMessage() != null ? job.getErrorMessage() : "PDF creation failed"));
                }
            }
        };
        activeJobLiveDatas.put(jobId, liveData);
        activeJobObservers.put(jobId, observer);
        liveData.observeForever(observer);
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

    public void generatePdfPreview(Context appContext, Uri pdfUri) {

        executor.execute(() -> {

            Bitmap bitmap = GetFirstPage.getFirstPageBitmap(appContext, pdfUri);
            pdfThumbnail.postValue(bitmap);


        });
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        detachJobObserver();
        executor.shutdown();
    }

}