# External Resources, On-Demand Downloads & Large Dependencies

This document tracks all external resources that **PDF Studio (PDF Forge)** downloads on demand after user action, as well as large bundled libraries and assets in the APK.

---

## 1. User-Triggered On-Demand Downloads (Cached Locally)

| Feature | Manager Class | Local Cache Directory | Remote Source | Trigger & Offline Behavior |
|---|---|---|---|---|
| **Editor & App Fonts** | [`FontManager`](app/src/main/java/com/harsh/pdfstudio/managers/FontManager.java) | `context.getFilesDir()/fonts/` | Google Fonts CSS2 API (`https://fonts.googleapis.com/css2?...` → `.ttf`) | Bundled `Poppins` & `Roboto` in `assets/fonts/`; other font families download when selected and are cached permanently for offline reuse. |
| **PaddleOCR Detection Model** | [`PaddleOcrManager`](app/src/main/java/com/harsh/pdfstudio/ocr/PaddleOcrManager.java) | `context.getFilesDir()/ocr_models/paddleocr/ch_PP-OCRv4_det_infer.onnx` | HuggingFace `SWHL/RapidOCR` (`PP-OCRv4/ch_PP-OCRv4_det_infer.onnx`) | Downloaded only when user taps **Get** on **Advanced OCR (PaddleOCR)**; reused offline afterward. |
| **PaddleOCR English Recognition + Dict** | [`PaddleOcrManager`](app/src/main/java/com/harsh/pdfstudio/ocr/PaddleOcrManager.java) | `context.getFilesDir()/ocr_models/paddleocr/en_PP-OCRv3_rec_infer.onnx`, `en_dict.txt` | HuggingFace `SWHL/RapidOCR` (`PP-OCRv3/en_PP-OCRv3_rec_infer.onnx`) + GitHub `PaddlePaddle/PaddleOCR` (`ppocr/utils/en_dict.txt`) | Downloaded on demand when **English** is selected with **Advanced OCR (PaddleOCR)**; cached offline. |
| **PaddleOCR Multilingual Recognition + Dict** | [`PaddleOcrManager`](app/src/main/java/com/harsh/pdfstudio/ocr/PaddleOcrManager.java) | `context.getFilesDir()/ocr_models/paddleocr/ch_PP-OCRv4_rec_infer.onnx`, `ppocr_keys_v1.txt` | HuggingFace `SWHL/RapidOCR` (`PP-OCRv4/ch_PP-OCRv4_rec_infer.onnx`) + GitHub `PaddlePaddle/PaddleOCR` (`ppocr/utils/ppocr_keys_v1.txt`) | Downloaded on demand when non-English Latin languages are selected with **Advanced OCR (PaddleOCR)**; cached offline. |

---

## 2. Remote Backend / Network Services

| Feature | Client Class | Endpoint / Mode | Notes |
|---|---|---|---|
| **Large PDF Compression (>190 MB)** | [`CompressPDF`](app/src/main/java/com/harsh/pdfstudio/ui/CompressPDF.java) | `https://pdf-compressor-backend-pjts.onrender.com` (HTTP + SignalR) | Files `<= 190 MB` run on-device; larger files upload to server. |
| **Office Conversion (DOCX / PPTX → PDF)** | [`OfficeApiConfig`](app/src/main/java/com/harsh/pdfstudio/utils/OfficeApiConfig.java) / [`OfficeConversionClient`](app/src/main/java/com/harsh/pdfstudio/utils/OfficeConversionClient.java) | `OfficeApiConfig.Mode.MOCK` (current build) | Configured for backend integration; currently in mock mode. |

---

## 3. Large Bundled Libraries & Assets (`app/build.gradle.kts` & `assets/`)

| Component | Artifact / Path | Purpose |
|---|---|---|
| **ONNX Runtime Android** | `com.microsoft.onnxruntime:onnxruntime-android:1.20.0` | Native `.so` runtime executing on-device PaddleOCR `.onnx` models. |
| **ML Kit Text Recognition (Latin)** | `com.google.mlkit:text-recognition:16.0.1` | Bundled offline Standard OCR for English & Latin languages. |
| **ML Kit Text Recognition (Devanagari)** | `com.google.mlkit:text-recognition-devanagari:16.0.1` | Bundled offline OCR for Hindi (Devanagari script). |
| **PDFBox-Android** | `com.tom-roush:pdfbox-android:2.0.27.0` | Vector PDF export (Sign), OCR PDF export, merge/split/rotate. |
| **AndroidPdfViewer (Pdfium)** | `com.github.DImuthuUpe:AndroidPdfViewer:3.1.0-beta.1` | Native PDF rendering in viewer. |
| **Bundled Fonts** | `app/src/main/assets/fonts/Poppins/` & `Roboto/` (~1.6 MB total) | Offline fallback & default editor fonts (`light`, `regular`, `medium`, `semibold`, `bold`). |
| **DOCX Viewer JS** | `app/src/main/assets/mammoth.browser.min.js` (~635 KB) | Client-side `.docx` HTML rendering in `DocxViewerActivity`. |
