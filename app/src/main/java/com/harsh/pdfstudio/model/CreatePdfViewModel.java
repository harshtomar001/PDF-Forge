package com.harsh.pdfstudio.model;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.harsh.pdfstudio.R;
import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.utils.File_Size;
import com.harsh.pdfstudio.utils.Event;
import com.harsh.pdfstudio.utils.GenerateName;
import com.harsh.pdfstudio.utils.GetFirstPage;
import com.vertlix.utils.file.GetFileName;
import com.vertlix.utils.pdf.Page_Count;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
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

        String fileName = GenerateName.generateUniqueName("PDF_");

        int totalPages = images.size();
        progressText.setValue(appContext.getString(R.string._0_d_pages_processed, totalPages));
        isLoading.setValue(true);
        GeneratePDF.PageSizeOption selectedSize = pageSize.getValue();
        GeneratePDF.PageMarginOption selectedMargin = pageMargin.getValue();
        GeneratePDF.QualityOption selectedQuality = qualityOption.getValue();

        executor.execute(() -> {

            try {
                File pdf = GeneratePDF.createPdf(
                        appContext,
                        new ArrayList<>(images),
                        fileName,
                        selectedSize,
                        selectedMargin,
                        selectedQuality,
                        (pagesDone, total) -> progressText.postValue(
                                pagesDone == 0
                                        ? appContext.getString(R.string._0_d_pages_processed, total)
                                        : appContext.getString(R.string.d_d_pages_processed, pagesDone, total)
                        )
                );

                Uri pdfUri = FileProvider.getUriForFile(
                        appContext,
                        appContext.getPackageName() + ".provider",
                        pdf
                );

                String name = GetFileName.getFileName(appContext, pdfUri);
                long size = File_Size.getFileSize(appContext, pdfUri);
                int pages = Page_Count.getPdfPageCount(appContext, pdfUri);

                SimpleDateFormat formatter = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault());
                String date = formatter.format(new Date());

                FileItem result = new FileItem(name, pdfUri, size, pages);
                result.setDate(date);

                lastOutput.postValue(result);

                pdfResultEvent.postValue(new Event<>(result));

                generatePdfPreview(appContext, pdfUri);

            } catch (Exception e) {

                errorEvent.postValue(new Event<>(e.getMessage()));


            } finally {

                isLoading.postValue(false);

            }
        });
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
        executor.shutdown();
    }

}