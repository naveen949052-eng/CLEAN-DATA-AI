# CleanData AI

**Transform Messy Data into Meaningful Data**

CleanData AI is a Java 21 and Spring Boot web application for uploading, analyzing, cleaning, visualizing and exporting tabular datasets. It supports CSV, XLSX and XLS files and uses Gemini only for optional, statistics-based assistant responses.

## Problem statement

Raw datasets often contain missing values, duplicate records, invalid entries, inconsistent formats and outliers. Manual review is slow, difficult to repeat and easy to make inconsistent.

## Proposed solution

CleanData AI provides a complete browser workflow:

1. Upload a CSV, XLSX or XLS dataset.
2. Preview the uploaded records.
3. Analyze actual data-quality rules.
4. Apply selected cleaning operations to a separate cleaned dataset.
5. Ask Gemini about the supplied dataset statistics.
6. Inspect charts and before/after comparisons.
7. Download cleaned CSV, XLSX or XLS files.
8. Generate a professional PDF data-quality report.

## Key features

- CSV, XLSX and XLS upload with a 10 MB default limit.
- Preview up to 20 records.
- Missing-value, duplicate, invalid-value, format and IQR outlier analysis.
- Rule-based quality scores and recommendations.
- Separate original and cleaned datasets.
- Cleaning history and remaining issue analysis.
- Optional Gemini explanation, chat and recommendations.
- Chart.js visualizations and column statistics.
- Original-versus-cleaned comparison.
- Streaming cleaned-data downloads.
- PDF reports with cover, overview, quality analysis, cleaning history and comparison.
- Responsive dashboard, upload, AI, visualization and report interfaces.

## Technology stack

- Java 21
- Spring Boot 3.5
- Maven Wrapper
- Spring Web and multipart upload
- Apache Commons CSV
- Apache POI
- Apache PDFBox
- HTML5, CSS3 and vanilla JavaScript
- Chart.js
- Gemini API

## Architecture

```text
Browser
  -> Static HTML/CSS/JavaScript
  -> Spring MVC REST controllers
  -> Dataset, quality, cleaning, visualization, export and report services
  -> Apache Commons CSV / Apache POI / Apache PDFBox
  -> UUID-named temporary file storage
  -> Optional Gemini API client
```

The application keeps dataset metadata and cleaning relationships in memory. Uploaded and cleaned files are stored in a configurable filesystem directory.

## Application workflow

1. Upload a supported file.
2. Preview and analyze the dataset.
3. Add cleaning operations to a review list.
4. Apply cleaning to create a separate cleaned dataset.
5. Review original and cleaned previews.
6. Use Gemini for optional statistics-based explanations.
7. Inspect visualizations and comparisons.
8. Download cleaned data or a PDF report.

## Screenshots

Add screenshots here before final submission:

- `docs/screenshots/home.png` — Home page
- `docs/screenshots/upload.png` — Upload and quality analysis
- `docs/screenshots/cleaning.png` — Cleaning workflow
- `docs/screenshots/ai.png` — Gemini assistant
- `docs/screenshots/visualization.png` — Visualizations and comparison
- `docs/screenshots/report.png` — PDF report

## API endpoints

### Datasets

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/datasets/upload` | Upload CSV, XLSX or XLS |
| GET | `/api/datasets` | List datasets and cleaned-state metadata |
| GET | `/api/datasets/summary` | Original uploaded dataset summary |
| GET | `/api/datasets/{id}/preview` | Preview a dataset |
| GET | `/api/datasets/{id}/analysis` | Run quality analysis |
| POST | `/api/datasets/{id}/clean` | Create a separate cleaned dataset |
| GET | `/api/datasets/{id}/cleaned` | Retrieve cleaned dataset metadata |
| GET | `/api/datasets/{id}/cleaned/history` | Retrieve cleaning history |

### Visualization

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/datasets/{id}/visualization` | Dataset visualization summary |
| GET | `/api/datasets/{id}/columns/{column}/statistics` | Column statistics |
| GET | `/api/datasets/{id}/comparison/{cleanedId}` | Before-and-after comparison |

### Downloads and reports

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/datasets/{id}/cleaned/download?format=csv` | Download cleaned CSV |
| GET | `/api/datasets/{id}/cleaned/download?format=xlsx` | Download cleaned XLSX |
| GET | `/api/datasets/{id}/cleaned/download?format=xls` | Download cleaned XLS |
| GET | `/api/datasets/{id}/report/pdf` | Download PDF quality report |

### Gemini assistant

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/ai/datasets/{id}/explain` | Explain supplied dataset statistics |
| POST | `/api/ai/datasets/{id}/chat` | Ask a dataset question |
| POST | `/api/ai/datasets/{id}/recommendations` | Request cleaning recommendations |
| POST | `/api/ai/datasets/{id}/cleaned-explanation` | Explain a cleaned dataset |

### Health

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/health` | Application health response |

## Local setup

Requirements:

- Java 21
- PowerShell or a compatible shell
- No separate Maven installation; the Maven Wrapper is included

From the project root:

```powershell
Set-Location 'C:\Users\chbha\OneDrive\Desktop\CLEAN DATA PROJECT USING JAVA\backend'
.\mvnw.cmd spring-boot:run
```

Open:

- `http://localhost:8080/index.html`
- `http://localhost:8080/dashboard.html`
- `http://localhost:8080/upload.html`
- `http://localhost:8080/ai.html`
- `http://localhost:8080/visualization.html`

## Gemini configuration

Gemini is optional. The application works without a key for upload, analysis, cleaning, visualization, downloads and reports.

```powershell
$env:GEMINI_API_KEY="your-key"
$env:GEMINI_MODEL="gemini-3.5-flash-lite"
.\mvnw.cmd spring-boot:run
```

Never place a Gemini key in frontend code or commit it to source control.

## Production configuration

The application reads these environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | Server port |
| `CLEANDATA_UPLOAD_DIR` | OS temporary directory | Uploaded and cleaned file directory |
| `CLEANDATA_MAX_FILE_SIZE` | `10MB` | Maximum file size |
| `CLEANDATA_MAX_REQUEST_SIZE` | `10MB` | Maximum multipart request |
| `GEMINI_API_KEY` | empty | Private Gemini key |
| `GEMINI_MODEL` | `gemini-3.5-flash-lite` | Gemini model |
| `GEMINI_ENDPOINT` | Google Generative Language endpoint | Gemini endpoint |
| `GEMINI_TIMEOUT_SECONDS` | `30` | Gemini timeout |

The frontend and API are served from the same origin. The project does not enable permissive cross-origin access.

## Docker deployment

The backend includes a Java 21 Dockerfile and Render Blueprint:

```text
backend/Dockerfile
backend/render.yaml
```

Build locally:

```powershell
Set-Location 'C:\Users\chbha\OneDrive\Desktop\CLEAN DATA PROJECT USING JAVA\backend'
docker build -t cleandata-ai .
docker run --rm -p 8080:8080 -e PORT=8080 cleandata-ai
```

For Render, create a Blueprint service from `backend/render.yaml`, set `GEMINI_API_KEY` in the Render dashboard, and deploy. A live deployment was not performed from this workspace.

## Deployment limitations

- Dataset metadata and cleaning relationships are stored in memory and are lost after restart.
- Uploaded files use a configurable filesystem directory.
- Container platforms may use ephemeral disks. Uploaded datasets will not persist after container replacement or restart unless a persistent volume is mounted and `CLEANDATA_UPLOAD_DIR` points to it.
- The current design is suitable for a hackathon demo, not for multi-instance production storage.
- A production-safe next step is to add durable database metadata and object storage or a persistent volume.

## Testing

Run the complete test suite:

```powershell
Set-Location 'C:\Users\chbha\OneDrive\Desktop\CLEAN DATA PROJECT USING JAVA\backend'
.\mvnw.cmd clean test
```

Build the deployable JAR:

```powershell
.\mvnw.cmd -DskipTests package
```

Automated tests cover upload, analysis, cleaning, AI with mocked Gemini responses, visualization, cleaned downloads, PDF reports, invalid IDs/formats and original-file preservation. No live Gemini key is required.

## Security notes

- UUID-named stored files prevent client-controlled paths.
- Original filenames are sanitized.
- Dataset IDs are validated.
- Upload extensions and a 10 MB default limit are enforced.
- API keys remain server-side.
- Download and report error responses do not expose filesystem paths.
- Frontend dataset and column values are escaped before HTML rendering.
- The application uses same-origin browser requests and does not configure permissive CORS.

## Future enhancements

- Durable database metadata and object storage.
- Authentication and per-user workspaces.
- Background processing for very large files.
- Persistent cleaning history.
- Configurable analysis rules.
- Additional export formats.
- Automated visual regression tests.

## GitHub readiness

No Git repository is currently initialized at this project path. Initialize or connect one only when you approve it:

```powershell
cd 'C:\Users\chbha\OneDrive\Desktop\CLEAN DATA PROJECT USING JAVA'
git init
git add .
git commit -m "Prepare CleanData AI for hackathon submission"
```

Do not push without approval.
