# CleanData AI — Hackathon Submission

## Project name

CleanData AI

## Tagline

Transform Messy Data into Meaningful Data.

## Short description

CleanData AI is a Java 21 Spring Boot application that uploads CSV, XLSX and XLS datasets, detects real data-quality problems, applies reviewable cleaning operations, explains dataset statistics through an optional Gemini assistant, visualizes before-and-after results and exports cleaned data or PDF reports.

## Problem statement

Raw tabular datasets frequently contain missing values, duplicates, invalid entries, inconsistent formats and outliers. Manual cleaning is repetitive, difficult to audit and easy to perform inconsistently.

## Solution

CleanData AI gives users a guided browser workflow from upload through analysis, cleaning, visualization and export. The backend calculates actual quality statistics and creates a separate cleaned dataset, so original files remain unchanged.

## How AI is used

Gemini is used only as an optional assistant for explanations, questions and cleaning recommendations. The backend sends dataset statistics and issue summaries—not full dataset contents—to Gemini. Responses are presented as suggestions requiring human review. The application also uses rule-based analysis without Gemini, and automated tests do not require a live key.

## Target users

- Students and researchers cleaning course or project datasets.
- Data analysts reviewing quality before reporting.
- Small teams with limited data-engineering support.
- Hackathon participants demonstrating a complete data-cleaning workflow.

## Innovation and impact

- Combines rule-based quality analysis with optional AI explanations.
- Preserves original files by creating separate cleaned datasets.
- Makes cleaning operations reviewable and auditable.
- Provides actual before-and-after metrics and downloadable PDF reports.
- Uses a browser-based, framework-free frontend with a Java backend.

## Technology stack

- Java 21
- Spring Boot 3.5
- Maven Wrapper
- Apache Commons CSV
- Apache POI
- Apache PDFBox
- HTML5, CSS3 and vanilla JavaScript
- Chart.js
- Gemini API

## Demo walkthrough — up to 3 minutes

1. **0:00–0:20 — Home and dashboard**
   - Open the home page and explain the problem.
   - Navigate to the dashboard and upload page.

2. **0:20–0:55 — Upload and analysis**
   - Upload the sample CSV.
   - Show the preview and run data-quality analysis.
   - Point out actual missing, duplicate, invalid or outlier findings.

3. **0:55–1:25 — Cleaning**
   - Add a missing-value or duplicate cleaning operation.
   - Apply cleaning and show that the cleaned dataset is separate.
   - Highlight modified cells, removed rows and remaining issues.

4. **1:25–1:50 — AI assistant**
   - Select the dataset in the AI page.
   - Generate an explanation or cleaning recommendation.
   - Explain that Gemini receives statistics, not full dataset contents.

5. **1:50–2:20 — Visualization**
   - Open visualizations and inspect a column.
   - Select the cleaned dataset and show before-and-after metrics.

6. **2:20–2:50 — Downloads and report**
   - Download cleaned CSV, XLSX or XLS.
   - Generate the PDF report.
   - Mention original-only report behavior when no cleaning exists.

7. **2:50–3:00 — Close**
   - Summarize preserved originals, actual rule-based results and optional AI assistance.

## Accuracy notes

- Do not claim permanent storage in the current deployment.
- Do not claim a live Gemini API call unless the key is configured and verified.
- Do not claim benchmark or performance numbers that were not measured.
- Do not claim that Gemini cleaned the dataset; it only provides suggestions.
