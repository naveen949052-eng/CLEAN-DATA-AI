document.addEventListener("DOMContentLoaded", () => {
  const datasetSelect = document.getElementById("visualizationDataset");
  const columnSelect = document.getElementById("columnSelect");
  const cleanedSelect = document.getElementById("cleanedDatasetSelect");
  const status = document.getElementById("visualizationStatus");
  const chartsSection = document.getElementById("visualizationCharts");
  const columnSection = document.getElementById("columnAnalysisSection");
  const comparisonSection = document.getElementById("comparisonSection");
  let chartInstances = {};

  const sidebarToggle = document.querySelector(".mobile-sidebar-toggle");
  const sidebar = document.querySelector(".sidebar");
  if (sidebarToggle && sidebar) {
    sidebarToggle.addEventListener("click", () => sidebar.classList.toggle("open"));
  }

  loadDatasets();

  datasetSelect.addEventListener("change", () => {
    if (!datasetSelect.value) {
      showEmpty("Select a dataset to begin.");
      return;
    }
    loadDataset(datasetSelect.value);
  });

  columnSelect.addEventListener("change", () => {
    if (columnSelect.value) loadColumn(datasetSelect.value, columnSelect.value);
  });

  cleanedSelect.addEventListener("change", () => {
    if (cleanedSelect.value && datasetSelect.value) {
      loadComparison(datasetSelect.value, cleanedSelect.value);
    } else {
      comparisonSection.hidden = true;
    }
  });

  async function loadDatasets() {
    try {
      const response = await fetch("/api/datasets");
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.message || "Could not load datasets.");
      datasetSelect.innerHTML = '<option value="">Select a dataset</option>';
      cleanedSelect.innerHTML = '<option value="">Optional comparison</option>';
      payload.data.forEach((dataset) => {
        const option = document.createElement("option");
        option.value = dataset.datasetId;
        option.textContent = `${dataset.fileName} · ${dataset.totalRows} rows`;
        datasetSelect.appendChild(option);
        if (dataset.cleaned) {
          const cleanedOption = option.cloneNode(true);
          cleanedSelect.appendChild(cleanedOption);
        }
      });
    } catch (error) {
      showEmpty(error.message);
    }
  }

  async function loadDataset(datasetId) {
    status.className = "loading-state";
    status.textContent = "Loading dataset visualizations...";
    chartsSection.hidden = true;
    columnSection.hidden = true;
    comparisonSection.hidden = true;
    try {
      const [visualResponse, previewResponse] = await Promise.all([
        fetch(`/api/datasets/${encodeURIComponent(datasetId)}/visualization`),
        fetch(`/api/datasets/${encodeURIComponent(datasetId)}/preview`)
      ]);
      const visualPayload = await visualResponse.json();
      const previewPayload = await previewResponse.json();
      if (!visualResponse.ok) throw new Error(visualPayload.message || "Visualization unavailable.");
      if (!previewResponse.ok) throw new Error(previewPayload.message || "Preview unavailable.");
      status.className = "success-state";
      status.textContent = "Visualizations updated";
      chartsSection.hidden = false;
      renderSummary(visualPayload.data);
      populateColumns(previewPayload.data.columnHeaders);
      renderCharts(visualPayload.data);
      setTimeout(() => status.classList.add("fade-status"), 1600);
    } catch (error) {
      showEmpty(error.message);
    }
  }

  function populateColumns(headers) {
    columnSelect.disabled = false;
    columnSelect.innerHTML = '<option value="">Select a column</option>';
    headers.forEach((header) => {
      const option = document.createElement("option");
      option.value = header;
      option.textContent = header;
      columnSelect.appendChild(option);
    });
  }

  async function loadColumn(datasetId, columnName) {
    columnSection.hidden = true;
    try {
      const response = await fetch(
        `/api/datasets/${encodeURIComponent(datasetId)}/columns/${encodeURIComponent(columnName)}/statistics`
      );
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.message || "Column statistics unavailable.");
      columnSection.hidden = false;
      renderColumn(payload.data);
    } catch (error) {
      showEmpty(error.message);
    }
  }

  async function loadComparison(originalId, cleanedId) {
    comparisonSection.hidden = true;
    try {
      const response = await fetch(
        `/api/datasets/${encodeURIComponent(originalId)}/comparison/${encodeURIComponent(cleanedId)}`
      );
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.message || "Comparison unavailable.");
      comparisonSection.hidden = false;
      renderComparison(payload.data);
    } catch (error) {
      showEmpty(error.message);
    }
  }

  function showEmpty(message) {
    status.className = "empty-state";
    status.textContent = message;
    chartsSection.hidden = true;
    columnSection.hidden = true;
    comparisonSection.hidden = true;
  }

  function renderSummary(summary) {
    document.getElementById("visualSummary").innerHTML =
      metricCard("Rows", summary.totalRows) +
      metricCard("Columns", summary.totalColumns) +
      metricCard("Missing values", summary.totalMissingValues) +
      metricCard("Duplicates", summary.duplicateRows) +
      metricCard("Invalid values", summary.totalInvalidValues) +
      metricCard("Outliers", summary.totalOutliers) +
      metricCard("Quality score", summary.qualityScore);
  }

  function metricCard(label, value) {
    return `<article><span>${escapeHtml(label)}</span><strong>${escapeHtml(value)}</strong></article>`;
  }

  function renderCharts(summary) {
    if (typeof Chart === "undefined") {
      showChartFallback();
      return;
    }
    destroyCharts();
    chartInstances.shape = makeChart("shapeChart", "bar", {
      labels: ["Rows", "Columns"],
      datasets: [{ label: "Count", data: [summary.totalRows, summary.totalColumns],
        backgroundColor: ["#6279df", "#9b79df"], borderRadius: 6 }]
    }, { scales: { y: { beginAtZero: true } } });

    chartInstances.missing = makeChart("missingChart", "bar", {
      labels: summary.missingByColumn.map((item) => item.columnName),
      datasets: [{ label: "Missing", data: summary.missingByColumn.map((item) => item.value),
        backgroundColor: "#6e82df", borderRadius: 5 }]
    }, { indexAxis: "y", scales: { x: { beginAtZero: true } } });

    chartInstances.duplicate = makeChart("duplicateChart", "doughnut", {
      labels: ["Unique", "Duplicate"],
      datasets: [{ data: [summary.uniqueRows, summary.duplicateRows],
        backgroundColor: ["#37ad87", "#f0a066"], borderWidth: 0 }]
    });

    chartInstances.invalid = makeChart("invalidChart", "bar", {
      labels: summary.invalidByColumn.map((item) => item.columnName),
      datasets: [{ label: "Invalid", data: summary.invalidByColumn.map((item) => item.value),
        backgroundColor: "#d8748f", borderRadius: 5 }]
    }, { scales: { y: { beginAtZero: true } } });

    chartInstances.outlier = makeChart("outlierChart", "bar", {
      labels: summary.outliersByColumn.map((item) => item.columnName),
      datasets: [{ label: "Outliers", data: summary.outliersByColumn.map((item) => item.value),
        backgroundColor: "#edb35b", borderRadius: 5 }]
    }, { scales: { y: { beginAtZero: true } } });

    chartInstances.quality = makeChart("qualityChart", "doughnut", {
      labels: ["Quality", "Remaining"],
      datasets: [{ data: [summary.qualityScore, Math.max(0, 100 - summary.qualityScore)],
        backgroundColor: ["#6579dc", "#edf0f7"], borderWidth: 0, cutout: "72%" }]
    });
  }

  function renderColumn(stats) {
    document.getElementById("columnTitle").textContent = stats.columnName;
    document.getElementById("columnSubtitle").textContent =
      `${escapeHtml(stats.dataType)} · ${stats.totalValues} values`;
    document.getElementById("columnStats").innerHTML =
      statCard("Data type", stats.dataType) +
      statCard("Total values", stats.totalValues) +
      statCard("Missing", stats.missingValues) +
      statCard("Unique", stats.uniqueValues) +
      statCard("Duplicate values", stats.duplicateValues) +
      statCard("Minimum", stats.minimum == null ? "N/A" : stats.minimum) +
      statCard("Maximum", stats.maximum == null ? "N/A" : stats.maximum) +
      statCard("Average", stats.average == null ? "N/A" : stats.average) +
      statCard("Median", stats.median == null ? "N/A" : stats.median);

    if (typeof Chart === "undefined") {
      showChartFallback();
      return;
    }
    destroyChart("distribution");
    chartInstances.distribution = makeChart("distributionChart",
      stats.dataType === "NUMERIC" ? "bar" : "bar",
      {
        labels: stats.frequentValues.map((item) => item.value),
        datasets: [{
          label: "Frequency",
          data: stats.frequentValues.map((item) => item.count),
          backgroundColor: "#7c67d9",
          borderRadius: 5
        }]
      }, { scales: { y: { beginAtZero: true } } });
  }

  function renderComparison(comparison) {
    document.getElementById("comparisonCards").innerHTML =
      comparisonCard("Quality score", comparison.qualityScore.originalValue,
        comparison.qualityScore.cleanedValue) +
      comparisonCard("Missing values", comparison.missingValues.originalValue,
        comparison.missingValues.cleanedValue) +
      comparisonCard("Duplicate rows", comparison.duplicateRows.originalValue,
        comparison.duplicateRows.cleanedValue) +
      comparisonCard("Invalid values", comparison.invalidValues.originalValue,
        comparison.invalidValues.cleanedValue) +
      comparisonCard("Outliers", comparison.outliers.originalValue,
        comparison.outliers.cleanedValue) +
      metricCard("Rows removed", comparison.removedRows) +
      metricCard("Cells modified", comparison.modifiedCells) +
      metricCard("Issues remaining", comparison.issuesRemaining) +
      metricCard("Score difference", comparison.scoreDifference);

    if (typeof Chart === "undefined") {
      showChartFallback();
      return;
    }
    destroyChart("comparison");
    destroyChart("improvement");
    chartInstances.comparison = makeChart("comparisonChart", "bar", {
      labels: ["Missing", "Duplicates", "Invalid", "Outliers"],
      datasets: [
        { label: "Original", data: [comparison.missingValues.originalValue,
          comparison.duplicateRows.originalValue, comparison.invalidValues.originalValue,
          comparison.outliers.originalValue], backgroundColor: "#9aa4b8", borderRadius: 5 },
        { label: "Cleaned", data: [comparison.missingValues.cleanedValue,
          comparison.duplicateRows.cleanedValue, comparison.invalidValues.cleanedValue,
          comparison.outliers.cleanedValue], backgroundColor: "#6279df", borderRadius: 5 }
      ]
    }, { scales: { y: { beginAtZero: true } } });

    chartInstances.improvement = makeChart("improvementChart", "doughnut", {
      labels: ["Original score", "Cleaned score"],
      datasets: [{ data: [comparison.qualityScore.originalValue,
        comparison.qualityScore.cleanedValue],
        backgroundColor: ["#adb5c7", "#43aa87"], borderWidth: 0 }]
    });
  }

  function statCard(label, value) {
    return `<article><span>${escapeHtml(label)}</span><strong>${escapeHtml(value)}</strong></article>`;
  }

  function comparisonCard(label, originalValue, cleanedValue) {
    return `<article><span>${escapeHtml(label)}</span><strong>${escapeHtml(originalValue)} → ${escapeHtml(cleanedValue)}</strong></article>`;
  }

  function makeChart(canvasId, type, data, extraOptions) {
    const canvas = document.getElementById(canvasId);
    if (!canvas) return null;
    return new Chart(canvas, {
      type,
      data,
      options: Object.assign({
        responsive: true,
        maintainAspectRatio: false,
        plugins: { legend: { labels: { boxWidth: 9, boxHeight: 9, usePointStyle: true, font: { size: 10 } } } }
      }, extraOptions || {})
    });
  }

  function destroyChart(canvasId) {
    if (chartInstances[canvasId]) {
      chartInstances[canvasId].destroy();
      delete chartInstances[canvasId];
    }
  }

  function destroyCharts() {
    Object.values(chartInstances).forEach((chart) => {
      if (chart) chart.destroy();
    });
    chartInstances = {};
  }

  function showChartFallback() {
    status.className = "empty-state";
    status.textContent = "Chart.js could not load. Dataset values remain available as summary cards.";
  }

  function escapeHtml(value) {
    return String(value)
      .replaceAll("&", "&amp;")
      .replaceAll("<", "&lt;")
      .replaceAll(">", "&gt;")
      .replaceAll('"', "&quot;");
  }
});
