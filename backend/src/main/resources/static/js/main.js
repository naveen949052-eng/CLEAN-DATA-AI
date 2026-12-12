let currentDatasetId = null;
let cleaningOperations = [];

document.addEventListener("DOMContentLoaded", () => {
  const menuToggle = document.querySelector(".menu-toggle");
  const navLinks = document.querySelector(".nav-links");
  if (menuToggle && navLinks) {
    menuToggle.addEventListener("click", () => {
      const open = navLinks.classList.toggle("open");
      menuToggle.setAttribute("aria-expanded", String(open));
    });

  }

  const sidebar = document.querySelector(".sidebar");
  const sidebarToggle = document.querySelector(".mobile-sidebar-toggle");
  if (sidebar && sidebarToggle) {
    sidebarToggle.addEventListener("click", () => sidebar.classList.toggle("open"));
  }

  document.querySelectorAll(".nav-links a, .sidebar-nav a").forEach((link) => {
    link.addEventListener("click", () => {
      if (navLinks) navLinks.classList.remove("open");
      if (sidebar && link.closest(".sidebar")) sidebar.classList.remove("open");
    });
  });

  setupUploadInterface();
  setupDashboard();
  setupCharts();
});

function setupUploadInterface() {
  const dropZone = document.getElementById("dropZone");
  const fileInput = document.getElementById("fileInput");
  if (!dropZone || !fileInput) return;

  const fileName = document.getElementById("fileName");
  const fileSize = document.getElementById("fileSize");
  const uploadButton = document.getElementById("uploadButton");
  const uploadMessage = document.getElementById("uploadMessage");
  const uploadProgress = document.getElementById("uploadProgress");
  const progressBar = document.getElementById("progressBar");
  const progressText = document.getElementById("progressText");

  ["dragenter", "dragover"].forEach((eventName) => {
    dropZone.addEventListener(eventName, (event) => {
      event.preventDefault();
      dropZone.classList.add("drag-over");
    });
  });
  ["dragleave", "drop"].forEach((eventName) => {
    dropZone.addEventListener(eventName, (event) => {
      event.preventDefault();
      dropZone.classList.remove("drag-over");
    });
  });
  dropZone.addEventListener("drop", (event) => {
    if (event.dataTransfer && event.dataTransfer.files.length) {
      fileInput.files = event.dataTransfer.files;
      updateSelectedFile();
    }
  });
  fileInput.addEventListener("change", updateSelectedFile);

  function updateSelectedFile() {
    const file = fileInput.files && fileInput.files[0];
    uploadMessage.className = "upload-message";
    uploadMessage.textContent = "";
    if (!file) {
      fileName.textContent = "No file selected";
      fileSize.textContent = "";
      uploadButton.disabled = true;
      return;
    }
    fileName.textContent = file.name;
    fileSize.textContent = formatBytes(file.size);
    uploadButton.disabled = false;
  }

  uploadButton.addEventListener("click", async () => {
    const file = fileInput.files && fileInput.files[0];
    if (!file) return;

    const formData = new FormData();
    formData.append("file", file);
    uploadButton.disabled = true;
    uploadButton.textContent = "Uploading...";
    uploadProgress.hidden = false;
    progressBar.style.width = "18%";
    progressText.textContent = "Uploading to CleanData AI...";
    uploadMessage.className = "upload-message";

    try {
      const xhr = new XMLHttpRequest();
      const response = await new Promise((resolve, reject) => {
        xhr.open("POST", "/api/datasets/upload");
        xhr.responseType = "json";
        xhr.upload.addEventListener("progress", (event) => {
          if (event.lengthComputable) {
            const percent = Math.max(18, Math.round((event.loaded / event.total) * 100));
            progressBar.style.width = percent + "%";
            progressText.textContent = "Uploading... " + percent + "%";
          }
        });
        xhr.addEventListener("load", () => {
          if (xhr.status >= 200 && xhr.status < 300) resolve(xhr.response);
          else {
            const message = xhr.response && xhr.response.message
              ? xhr.response.message
              : "The file could not be uploaded.";
            reject(new Error(message));
          }
        });
        xhr.addEventListener("error", () => reject(new Error("Unable to connect to the server.")));
        xhr.send(formData);
      });

      progressBar.style.width = "100%";
      progressText.textContent = "Processing complete";
      uploadMessage.className = "upload-message success";
      uploadMessage.textContent = response.message;
      renderPreview(response.data);
    } catch (error) {
      uploadProgress.hidden = true;
      uploadMessage.className = "upload-message error";
      uploadMessage.textContent = error.message;
    } finally {
      uploadButton.disabled = false;
      uploadButton.textContent = "Upload Dataset";
    }
  });

  document.getElementById("resetUpload").addEventListener("click", () => {
    fileInput.value = "";
    fileName.textContent = "No file selected";
    fileSize.textContent = "";
    uploadButton.disabled = true;
    uploadProgress.hidden = true;
    uploadMessage.className = "upload-message";
    document.getElementById("previewSection").hidden = true;
    cleaningOperations = [];
    renderCleaningOperationList();
  });

  document.getElementById("analyzeDatasetButton").addEventListener("click", () => {
    analyzeDataset();
  });

  document.getElementById("addCleaningOperation").addEventListener("click", () => {
    addCleaningOperation();
  });
  document.getElementById("applyCleaningButton").addEventListener("click", () => {
    applyCleaning();
  });
}

async function analyzeDataset() {
  if (!currentDatasetId) return;
  const button = document.getElementById("analyzeDatasetButton");
  const status = document.getElementById("analysisStatus");
  const analysisSection = document.getElementById("qualityAnalysis");
  button.disabled = true;
  button.textContent = "Analyzing...";
  status.className = "analysis-loading";
  status.textContent = "Calculating quality metrics...";
  analysisSection.hidden = true;

  try {
    const response = await fetch("/api/datasets/" + encodeURIComponent(currentDatasetId) + "/analysis");
    const payload = await response.json();
    if (!response.ok) throw new Error(payload.message || "Dataset analysis failed.");
    renderAnalysis(payload.data);
    status.className = "analysis-success";
    status.textContent = "Analysis complete";
  } catch (error) {
    status.className = "analysis-error";
    status.textContent = error.message;
  } finally {
    button.disabled = false;
    button.textContent = "Analyze Again";
  }
}

function renderAnalysis(analysis) {
  const section = document.getElementById("qualityAnalysis");
  section.hidden = false;

  document.getElementById("qualitySummary").innerHTML =
    `<article class="score-card"><div class="quality-score">${analysis.qualityScore}</div><div><span>Overall score</span><strong>${escapeHtml(analysis.qualityCategory)}</strong></div></article>` +
    `<article class="metric-card"><span>Missing values</span><strong>${analysis.totalMissingValues}</strong><small>${analysis.missingPercentage}% of cells</small></article>` +
    `<article class="metric-card"><span>Duplicate records</span><strong>${analysis.duplicateRows}</strong><small>${analysis.duplicatePercentage}% of rows</small></article>` +
    `<article class="metric-card"><span>Invalid values</span><strong>${analysis.invalidValues}</strong><small>Rule-based detections</small></article>` +
    `<article class="metric-card"><span>Outliers</span><strong>${analysis.outliers}</strong><small>IQR method</small></article>`;

  const impact = analysis.impact;
  document.getElementById("qualityGrid").innerHTML =
    `<article><span>Missing impact</span><strong>${impact.missingImpact}</strong></article>` +
    `<article><span>Duplicate impact</span><strong>${impact.duplicateImpact}</strong></article>` +
    `<article><span>Invalid impact</span><strong>${impact.invalidImpact}</strong></article>` +
    `<article><span>Format impact</span><strong>${impact.inconsistentImpact}</strong></article>` +
    `<article><span>Outlier impact</span><strong>${impact.outlierImpact}</strong></article>`;

  const columnContainer = document.getElementById("columnAnalysis");
  columnContainer.innerHTML = "";
  analysis.columnAnalysis.forEach((column) => {
    const outlierText = column.outlier.applicable
      ? `<small>Outliers: ${column.outlier.count} · Bounds: ${column.outlier.lowerBound} to ${column.outlier.upperBound}</small>`
      : `<small>Outliers: Not applicable</small>`;
    const invalidText = column.invalidExamples.length
      ? `<small>Examples: ${escapeHtml(column.invalidExamples.join(", "))}</small>`
      : "";
    const inconsistentText = column.inconsistentExamples.length
      ? `<small>Formats: ${escapeHtml(column.inconsistentExamples.join(", "))}</small>`
      : "";
    const card = document.createElement("article");
    card.className = "column-result";
    card.innerHTML =
      `<div><strong>${escapeHtml(column.columnName)}</strong><span>${column.missingCount} missing · ${column.missingPercentage}%</span></div>` +
      `<div><small>Invalid values: ${column.invalidCount}</small>${invalidText}</div>` +
      `<div><small>Format issues: ${column.inconsistentCount}</small>${inconsistentText}</div>` +
      outlierText;
    columnContainer.appendChild(card);
  });

  const recommendationContainer = document.getElementById("qualityRecommendations");
  recommendationContainer.innerHTML = analysis.recommendations
    .map((recommendation) => `<div class="recommendation">✓ ${escapeHtml(recommendation)}</div>`)
    .join("");

  section.scrollIntoView({ behavior: "smooth", block: "start" });
}

function addCleaningOperation() {
  const operationSelect = document.getElementById("cleaningOperation");
  const columnSelect = document.getElementById("cleaningColumn");
  const valueInput = document.getElementById("cleaningValue");
  const operation = operationSelect.value;
  const column = columnSelect.value;
  const columnOptional = ["remove_duplicates", "keep_outliers"].includes(operation);
  if (!operation) return;
  if (!columnOptional && !column) {
    document.getElementById("cleaningStatus").className = "analysis-error";
    document.getElementById("cleaningStatus").textContent = "Select a column for this operation.";
    return;
  }
  if ((operation === "fill_custom" || operation === "replace_invalid_custom") && !valueInput.value.trim()) {
    document.getElementById("cleaningStatus").className = "analysis-error";
    document.getElementById("cleaningStatus").textContent = "Enter a replacement value.";
    return;
  }
  cleaningOperations.push({
    column: columnOptional ? "All columns" : column,
    operation,
    value: valueInput.value.trim()
  });
  valueInput.value = "";
  renderCleaningOperationList();
  document.getElementById("cleaningStatus").textContent = "";
}

function renderCleaningOperationList() {
  const container = document.getElementById("cleaningOperationList");
  const applyButton = document.getElementById("applyCleaningButton");
  if (!cleaningOperations.length) {
    container.innerHTML = "<p>No operations added.</p>";
    applyButton.disabled = true;
    return;
  }
  container.innerHTML = cleaningOperations.map((item, index) =>
    `<div class="operation-item"><span><strong>${index + 1}</strong> ${escapeHtml(item.operation.replaceAll("_", " "))}</span>` +
    `<small>${escapeHtml(item.column)}${item.value ? " · Value: " + escapeHtml(item.value) : ""}</small>` +
    `<button type="button" onclick="removeCleaningOperation(${index})">Remove</button></div>`
  ).join("");
  applyButton.disabled = false;
}

function removeCleaningOperation(index) {
  cleaningOperations.splice(index, 1);
  renderCleaningOperationList();
}

async function applyCleaning() {
  if (!currentDatasetId || !cleaningOperations.length) return;
  const button = document.getElementById("applyCleaningButton");
  const status = document.getElementById("cleaningStatus");
  button.disabled = true;
  button.textContent = "Applying...";
  status.className = "analysis-loading";
  status.textContent = "Creating cleaned dataset...";

  try {
    const response = await fetch("/api/datasets/" + encodeURIComponent(currentDatasetId) + "/clean", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ operations: cleaningOperations })
    });
    const payload = await response.json();
    if (!response.ok) throw new Error(payload.message || "Cleaning could not be applied.");
    renderCleaningResult(payload.data);
    status.className = "analysis-success";
    status.textContent = "Cleaning complete";
  } catch (error) {
    status.className = "analysis-error";
    status.textContent = error.message;
  } finally {
    button.disabled = false;
    button.textContent = "Apply Cleaning";
  }
}

function renderCleaningResult(result) {
  const section = document.getElementById("cleaningResults");
  section.hidden = false;
  document.getElementById("cleaningSummary").innerHTML =
    `<article><span>Original rows</span><strong>${result.originalRowCount}</strong></article>` +
    `<article><span>Cleaned rows</span><strong>${result.cleanedRowCount}</strong></article>` +
    `<article><span>Removed rows</span><strong>${result.removedRows}</strong></article>` +
    `<article><span>Modified cells</span><strong>${result.modifiedCells}</strong></article>` +
    `<article><span>Remaining score</span><strong>${result.remainingAnalysis.qualityScore}</strong></article>`;

  renderComparisonTable("originalComparisonTable", result.originalPreview);
  renderComparisonTable("cleanedComparisonTable", result.cleanedPreview);

  document.getElementById("cleaningHistory").innerHTML = result.history.length
    ? result.history.map((entry) =>
        `<div class="recommendation"><strong>${escapeHtml(entry.operation)}</strong> — ${escapeHtml(entry.summary)}<small>${entry.modifiedCells} modified · ${entry.removedRows} removed</small></div>`
      ).join("")
    : "<p>No cleaning history.</p>";

  document.getElementById("remainingIssues").innerHTML = result.remainingAnalysis.recommendations.length
    ? result.remainingAnalysis.recommendations.map((item) =>
        `<div class="recommendation">! ${escapeHtml(item)}</div>`).join("")
    : '<div class="recommendation">No remaining issues detected.</div>';

  section.scrollIntoView({ behavior: "smooth", block: "start" });
}

function renderComparisonTable(tableId, dataset) {
  const table = document.getElementById(tableId);
  const thead = table.querySelector("thead");
  const tbody = table.querySelector("tbody");
  thead.innerHTML = '<tr><th>#</th>' +
    dataset.columnHeaders.map((header) => '<th>' + escapeHtml(header) + '</th>').join("") + '</tr>';
  tbody.innerHTML = dataset.records.map((record, index) =>
    '<tr><td class="row-number">' + (index + 1) + '</td>' +
    dataset.columnHeaders.map((header, columnIndex) => {
      const value = record[columnIndex];
      return value == null || value === ""
        ? '<td class="empty-cell">(empty)</td>'
        : '<td>' + escapeHtml(value) + '</td>';
    }).join("") + '</tr>'
  ).join("");
}

function renderPreview(dataset) {
  currentDatasetId = dataset.datasetId;
  cleaningOperations = [];
  document.getElementById("cleaningDatasetName").value = dataset.fileName;
  const columnSelect = document.getElementById("cleaningColumn");
  columnSelect.innerHTML = '<option value="">Select a column</option>';
  dataset.columnHeaders.forEach((header) => {
    const option = document.createElement("option");
    option.value = header;
    option.textContent = header;
    columnSelect.appendChild(option);
  });
  renderCleaningOperationList();
  const section = document.getElementById("previewSection");
  section.hidden = false;
  document.getElementById("previewTitle").textContent = dataset.fileName;
  document.getElementById("previewSubtitle").textContent =
    `${dataset.totalRows} rows · ${dataset.totalColumns} columns · ${dataset.fileSizeDisplay}`;

  document.getElementById("previewMeta").innerHTML =
    `<span>Format: ${escapeHtml(dataset.fileFormat)}</span>` +
    `<span>Status: ${escapeHtml(dataset.status)}</span>` +
    `<span>Dataset ID: ${escapeHtml(dataset.datasetId)}</span>`;

  const table = document.getElementById("previewTable");
  const thead = table.querySelector("thead");
  const tbody = table.querySelector("tbody");
  thead.innerHTML = "";
  tbody.innerHTML = "";

  const headerRow = document.createElement("tr");
  headerRow.innerHTML = '<th>#</th>';
  dataset.columnHeaders.forEach((header) => {
    const th = document.createElement("th");
    th.textContent = header;
    headerRow.appendChild(th);
  });
  thead.appendChild(headerRow);

  dataset.records.forEach((record, index) => {
    const tr = document.createElement("tr");
    const rowNumber = document.createElement("td");
    rowNumber.className = "row-number";
    rowNumber.textContent = String(index + 1);
    tr.appendChild(rowNumber);

    dataset.columnHeaders.forEach((header, columnIndex) => {
      const td = document.createElement("td");
      const value = record[columnIndex];
      if (value === "" || value == null) {
        td.textContent = "(empty)";
        td.className = "empty-cell";
      } else {
        td.textContent = value;
      }
      tr.appendChild(td);
    });
    tbody.appendChild(tr);
  });

  section.scrollIntoView({ behavior: "smooth", block: "start" });
}

async function setupDashboard() {
  const summaryElement = document.getElementById("totalDatasets");
  if (!summaryElement) return;

  try {
    const response = await fetch("/api/datasets/summary");
    if (!response.ok) throw new Error("Could not load uploaded datasets.");
    const payload = await response.json();
    const summary = payload.data;
    document.getElementById("totalDatasets").textContent = summary.totalDatasets;
    document.getElementById("totalRows").textContent = summary.totalRowsProcessed.toLocaleString();
    await updateDashboardQualityMetrics(summary.recentDatasets);

    const rows = document.getElementById("recentDatasetRows");
    if (summary.recentDatasets.length === 0) {
      rows.innerHTML = '<tr><td colspan="4">No datasets uploaded yet.</td></tr>';
      return;
    }

    rows.innerHTML = "";
    summary.recentDatasets.slice(0, 5).forEach((dataset) => {
      const tr = document.createElement("tr");
      const formatClass = dataset.fileType === "CSV" ? "" : "excel";
      tr.innerHTML =
        `<td><span class="file-icon ${formatClass}">${escapeHtml(dataset.fileType)}</span><strong>${escapeHtml(dataset.fileName)}</strong></td>` +
        `<td>${dataset.totalRows.toLocaleString()}</td>` +
        `<td><span class="quality-badge">${escapeHtml(dataset.status)}</span></td>` +
        `<td>${escapeHtml(dataset.fileSizeDisplay)}</td>`;
      rows.appendChild(tr);
    });
  } catch (error) {
    document.getElementById("totalDatasets").textContent = "0";
    document.getElementById("totalRows").textContent = "0";
  }
}

async function updateDashboardQualityMetrics(datasets) {
  const issueElement = document.getElementById("issuesDetected");
  const qualityElement = document.getElementById("averageQualityScore");
  if (!issueElement || !qualityElement || !datasets.length) return;

  const analyses = await Promise.all(datasets.map(async (dataset) => {
    try {
      const response = await fetch("/api/datasets/" + encodeURIComponent(dataset.datasetId) + "/analysis");
      if (!response.ok) return null;
      const payload = await response.json();
      return payload.data;
    } catch (_) {
      return null;
    }
  }));
  const valid = analyses.filter((analysis) => analysis != null);
  if (!valid.length) return;
  const issueCount = valid.reduce((total, analysis) => total + analysis.issues.length, 0);
  const averageScore = Math.round(valid.reduce((total, analysis) =>
    total + analysis.qualityScore, 0) / valid.length);
  issueElement.textContent = issueCount.toLocaleString();
  qualityElement.textContent = averageScore + "%";
}

function setupCharts() {
  if (typeof Chart === "undefined") return;
  const qualityCanvas = document.getElementById("qualityChart");
  if (qualityCanvas) {
    new Chart(qualityCanvas, {
      type: "doughnut",
      data: {
        labels: ["Clean", "Missing", "Duplicates", "Invalid"],
        datasets: [{ data: [72, 12, 8, 8], backgroundColor: ["#6279df", "#9b79df", "#5db7c9", "#f0b05c"], borderWidth: 0, cutout: "72%" }]
      },
      options: { responsive: true, maintainAspectRatio: false, plugins: { legend: { position: "bottom", labels: { boxWidth: 8, boxHeight: 8, usePointStyle: true, font: { size: 10 } } } } }
    });
  }

  const activityCanvas = document.getElementById("activityChart");
  if (activityCanvas) {
    new Chart(activityCanvas, {
      type: "bar",
      data: {
        labels: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"],
        datasets: [
          { label: "Uploaded", data: [0, 0, 0, 0, 0, 0, 0], backgroundColor: "#6279df", borderRadius: 5, barPercentage: 0.55 }
        ]
      },
      options: { responsive: true, maintainAspectRatio: false, scales: { x: { grid: { display: false }, ticks: { font: { size: 9 } } }, y: { beginAtZero: true, grid: { color: "#f0f2f6" }, ticks: { font: { size: 9 } } } }, plugins: { legend: { position: "bottom", labels: { boxWidth: 8, boxHeight: 8, usePointStyle: true, font: { size: 10 } } } } }
    });
  }
}

function formatBytes(bytes) {
  if (bytes < 1024) return bytes + " B";
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + " KB";
  return (bytes / (1024 * 1024)).toFixed(1) + " MB";
}

function escapeHtml(value) {
  return String(value)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}
