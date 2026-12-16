# PDF Forge — PROD-4A Office Conversion Backend Readiness Report

- **Task ID:** `PDF_FORGE_PROD_4A_OFFICE_BACKEND_READINESS_AUDIT`
- **Task Type:** Strict Read-Only Backend & Integration Audit
- **Executive Verdict:** **`NOT_READY`**

---

## 1. Inspected Repositories & Working-Tree Status

No files were modified in the backend repository (`D:\pdf_studio_backend\c_sharp\docx_pptx_pdf_server`), and only `PDF_FORGE_PROD_4A_BACKEND_READINESS_REPORT.md` was created in the Android repository (`C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`). All existing uncommitted work in both repositories was preserved.

### 1.1 Backend Repository
- **Path:** `D:\pdf_studio_backend\c_sharp\docx_pptx_pdf_server`
- **Branch:** `dev_phase-1`
- **HEAD:** `175d2fdaf719bdbe05f33660c5ef7b09948d34a0`
- **Target Framework:** `.NET 10` (`net10.0`, `Microsoft.AspNetCore.OpenApi 10.0.15`)
- **Docker Compose (`compose.yaml`):** `api` (`5291:8080`, `Gotenberg__BaseUrl=http://gotenberg:3000`, `ASPNETCORE_ENVIRONMENT=Production`) + `gotenberg` (`gotenberg/gotenberg:9-libreoffice`)
- **Pre-existing Working-Tree Status (`git status --short`):**
  - `AM Configuration/ConversionLimitOptions.cs`, `AM Configuration/GotenbergOptions.cs`, `M Configuration/StoragePaths.cs`, `M ConversionService/GotenbergConversionService.cs`, `M PdfStudioApi.csproj`, `M Program.cs`, `M Tests/PdfStudioApi.Tests/GotenbergConversionServiceTests.cs`, `AM Tests/PdfStudioApi.Tests/GotenbergOptionsTest.cs`, `M Tests/PdfStudioApi.Tests/StoragePathsTests.cs`, `M appsettings.json`
- **Backend Unit Tests (`dotnet test`):** **70 / 70 PASSED** in `PdfStudioApi.Tests` (`0` failed, `0` skipped; mocked `HttpClient`/unit tests only — live Gotenberg container conversion was **NOT TESTED**).

### 1.2 Android Repository
- **Path:** `C:\Users\harsh\AndroidStudioProjects\PDF_Formatter`
- **Branch:** `dev_phase3` | **HEAD:** `a3746ca4b0debae7ac83d38e238f38e22160eb35`
- **Working-Tree Status:** All pre-existing Phase 3, `PROD-1`, `PROD-2`, and `PROD-3A` files preserved, plus `PDF_FORGE_PROD_4A_BACKEND_READINESS_REPORT.md` created.

---

## 2. DOCX Conversion Assessment (`NOT_IMPLEMENTED` — P0)

- **Location:** `Controllers/Pdf_ST_Controllers.cs:262-266`
- **Verified Behavior:**
  ```csharp
  [HttpPost("docx-to-pdf")]
  public async Task<IActionResult> ConvertDocxToPdf(IFormFile file)
  {
      return Ok("success");
  }
  ```
- **Gaps:**
  1. Returns `200 OK` `"success"` (`text/plain`) without reading `file`, validating `.docx`/`.doc`, saving to `StoragePaths.DocumentUploadDirectory` (`uploadDOC`), or calling Gotenberg.
  2. `GotenbergConversionService.cs:43-50` only maps `.pptx` and `.ppt` (throws `NotSupportedException` for `.docx`/`.doc`).
  3. No `DocumentFileValidator` exists for `.docx`/`.doc` (unlike `PresentationFileValidator` for `.pptx`/`.ppt`).
- **Impact:** Android `OfficeConversionClient` rejects the `text/plain` `"success"` response (`"Unexpected response type: text/plain"` / `"Invalid server response: not a PDF"`).

---

## 3. PPTX Conversion Assessment (Implemented in Source; Live Gotenberg Unverified)

- **Location:** `Controllers/Pdf_ST_Controllers.cs:43-261` + `ConversionService/GotenbergConversionService.cs:27-253`
- **Verified Source Behavior:**
  - Validates non-empty file and `.pptx`/`.ppt` extension, saves to `uploadPPT`, validates structure/ZIP-bomb limits via `PresentationFileValidator`.
  - Acquires `static readonly SemaphoreSlim _conversionLock = new SemaphoreSlim(1, 1)` (1 concurrent conversion process-wide).
  - Posts multipart field `"files"` to Gotenberg `/forms/libreoffice/convert`, enforces `MaxGeneratedPdfSizeBytes` (`100 MB` = `104,857,600` bytes), checks `application/pdf` and `%PDF-` signature, returns `PhysicalFile(..., "application/pdf", pptName + ".pdf")`, and cleans up `inputPath` + `outputPath` in `Response.OnCompleted` (and `catch`) plus `TemporaryFileCleanupService`.
- **Untested / Risk Areas:** Live `gotenberg/gotenberg:9-libreoffice` execution under real `.pptx`/`.ppt` payloads and memory limits was **NOT TESTED**; `compose.yaml` has no memory/CPU limits on `gotenberg` or `api`.

---

## 4. Deployment, Security & Reliability Assessment

- **No Production HTTPS Deployment (`P0`):** `compose.yaml` exposes HTTP `5291:8080`, `appsettings.Development.json` points to `http://localhost:3000`, and Android `OfficeApiConfig.java:41-42` still uses `Mode.MOCK` and `"https://api.pdfstudio.example"`.
- **Reverse-Proxy / HTTPS Configuration:** `Program.cs:135` calls `app.UseHttpsRedirection()` without `UseForwardedHeaders()` for reverse-proxy TLS termination.
- **Abuse / Auth / Health:** No authentication, API key, or rate limiting on `/PDFStudio/*`; no `/health` readiness check verifying Gotenberg connectivity (only `GET /PDFStudio/hello`).

---

## 5. Android ↔ Backend API Contract Comparison

| Contract Aspect | Android (`OfficeApiConfig` / `OfficeConversionClient` / `ApiClient`) | Backend (`PDFStudioController` / `Program.cs`) | Mismatch / Risk |
|---|---|---|---|
| Endpoints | `/PdfStudio/pptx-to-pdf`, `/PdfStudio/docx-to-pdf` | `[Route("[controller]")]` -> `/PDFStudio/pptx-to-pdf`, `/PDFStudio/docx-to-pdf` | Case difference (ASP.NET is case-insensitive, but reverse proxies/WAFs may not be) |
| Multipart field | `"file"` (`OfficeConversionClient.java:207`) | `IFormFile file` (`Pdf_ST_Controllers.cs:45,263`) | Match |
| Extensions | `.pptx` only, `.docx` only | `.pptx`/`.ppt`; DOCX not implemented | Minor (`.ppt`/`.doc` support alignment) |
| Timeouts | `ApiClient`: 60s connect, 120s write, 120s read | Gotenberg `HttpClient`: 5 min (`300s`); Kestrel headers 10 min | **Mismatch:** Android times out at `120s` while backend runs up to `300s` |
| Max upload / output | No pre-upload size cap on Android | `600 MB` upload (`UploadLimits`), `100 MB` PDF output (`ConversionLimits`) | Large uploads may hit `413` or mobile `120s` write/read timeout |
| Response format | Expects `application/pdf` (or `octet-stream`) + `%PDF-` bytes | PPTX returns `application/pdf` file; DOCX returns `200 OK "success"` (`text/plain`) | **P0 Blocker:** DOCX fails Android PDF validation |
| Error format | Reads HTTP status code (`"Server error: " + code`) | `BadRequest("...")` or `ProblemDetails` (500) | Compatible |

---

## 6. Prioritized Blockers & Dependency-Aware Roadmap

1. **Batch `PROD-4B` — Backend DOCX Implementation & Contract Alignment** *(Backend repo only)*
   - Generalize `IConversionService` / `GotenbergConversionService` to convert `.docx`/`.doc` (using `uploadDOC`) alongside `.pptx`/`.ppt`.
   - Add `DocumentFileValidator` (ZIP/XML/OLE validation for `.docx`/`.doc`).
   - Implement `ConvertDocxToPdf` in `PDFStudioController` matching `ConvertPptxToPdf` (validation, semaphore, Gotenberg, `%PDF-` check, cleanup).
   - Add `/health` endpoint, `UseForwardedHeaders()`, and `compose.yaml` memory limits; expand `PdfStudioApi.Tests`.
2. **Batch `PROD-4C` — Production HTTPS Deployment & Live Gotenberg Verification** *(Depends on `PROD-4B`)*
   - Deploy `api` + `gotenberg` behind HTTPS with real domain/TLS, verify `/health`, live DOCX/PPTX conversions, timeout alignment, and abuse/rate limits.
3. **Batch `PROD-4D` — Android Office Integration & Release Enforcement** *(Depends on `PROD-4C`)*
   - Wire `BuildConfig` endpoint & `Mode.REMOTE` for `release` in `app/build.gradle.kts` / `OfficeApiConfig.java`, prohibit `Mode.MOCK` in `release`, align `OfficeConversionClient` read/write timeouts & pre-upload size guard, and run end-to-end Android ↔ backend tests.

---

## 7. Explicitly Unverified Areas

- Live `gotenberg/gotenberg:9-libreoffice` conversion of real `.pptx`, `.ppt`, `.docx`, and `.doc` files.
- Live HTTPS reverse-proxy deployment, TLS termination, and cold-start/memory behavior under load.
- End-to-end Android `Docx_to_Pdf` / `Pptx_To_Pdf` against a deployed backend.
