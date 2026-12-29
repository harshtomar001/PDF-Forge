package com.harsh.pdfstudio;

import static org.junit.Assert.assertEquals;

import com.harsh.pdfstudio.creation.GeneratePDF;
import com.harsh.pdfstudio.managers.SettingsManager;
import com.harsh.pdfstudio.model.CreatePdfViewModel;
import com.harsh.pdfstudio.model.MergePdfViewModel;
import com.harsh.pdfstudio.ui.MergePdfActivity;

import org.junit.Test;

/**
 * JVM unit tests verifying centralized PageSize and PageMargin mappings
 * for Create PDF and Merge PDF.
 */
public class SettingsMappingUnitTest {

    @Test
    public void createPdfViewModel_mapsAllPageSizes() {
        assertEquals(GeneratePDF.PageSizeOption.ORIGINAL,
                CreatePdfViewModel.mapPageSize(SettingsManager.PageSize.ORIGINAL));
        assertEquals(GeneratePDF.PageSizeOption.ORIGINAL,
                CreatePdfViewModel.mapPageSize(null));
        assertEquals(GeneratePDF.PageSizeOption.A4,
                CreatePdfViewModel.mapPageSize(SettingsManager.PageSize.A4));
        assertEquals(GeneratePDF.PageSizeOption.A4,
                CreatePdfViewModel.mapPageSize(SettingsManager.PageSize.A3));
        assertEquals(GeneratePDF.PageSizeOption.LETTER,
                CreatePdfViewModel.mapPageSize(SettingsManager.PageSize.LETTER));
        assertEquals(GeneratePDF.PageSizeOption.LETTER,
                CreatePdfViewModel.mapPageSize(SettingsManager.PageSize.LEGAL));
    }

    @Test
    public void createPdfViewModel_mapsAllPageMargins() {
        assertEquals(GeneratePDF.PageMarginOption.NONE,
                CreatePdfViewModel.mapPageMargin(null));
        assertEquals(GeneratePDF.PageMarginOption.NONE,
                CreatePdfViewModel.mapPageMargin(SettingsManager.PageMargin.NONE));
        assertEquals(GeneratePDF.PageMarginOption.SMALL,
                CreatePdfViewModel.mapPageMargin(SettingsManager.PageMargin.SMALL));
        assertEquals(GeneratePDF.PageMarginOption.LARGE,
                CreatePdfViewModel.mapPageMargin(SettingsManager.PageMargin.MEDIUM));
        assertEquals(GeneratePDF.PageMarginOption.LARGE,
                CreatePdfViewModel.mapPageMargin(SettingsManager.PageMargin.LARGE));
    }

    @Test
    public void mergePdfViewModel_mapsAllPageSizes() {
        assertEquals(MergePdfActivity.PageSizeMode.ORIGINAL,
                MergePdfViewModel.mapPageSize(SettingsManager.PageSize.ORIGINAL));
        assertEquals(MergePdfActivity.PageSizeMode.A4,
                MergePdfViewModel.mapPageSize(SettingsManager.PageSize.A4));
        assertEquals(MergePdfActivity.PageSizeMode.A3,
                MergePdfViewModel.mapPageSize(SettingsManager.PageSize.A3));
        assertEquals(MergePdfActivity.PageSizeMode.LETTER,
                MergePdfViewModel.mapPageSize(SettingsManager.PageSize.LETTER));
        assertEquals(MergePdfActivity.PageSizeMode.LEGAL,
                MergePdfViewModel.mapPageSize(SettingsManager.PageSize.LEGAL));
    }

    @Test
    public void mergePdfViewModel_mapsAllPageMargins() {
        assertEquals(MergePdfActivity.PageMargin.NONE,
                MergePdfViewModel.mapPageMargin(null));
        assertEquals(MergePdfActivity.PageMargin.NONE,
                MergePdfViewModel.mapPageMargin(SettingsManager.PageMargin.NONE));
        assertEquals(MergePdfActivity.PageMargin.SMALL,
                MergePdfViewModel.mapPageMargin(SettingsManager.PageMargin.SMALL));
        assertEquals(MergePdfActivity.PageMargin.MEDIUM,
                MergePdfViewModel.mapPageMargin(SettingsManager.PageMargin.MEDIUM));
        assertEquals(MergePdfActivity.PageMargin.LARGE,
                MergePdfViewModel.mapPageMargin(SettingsManager.PageMargin.LARGE));
    }
}
