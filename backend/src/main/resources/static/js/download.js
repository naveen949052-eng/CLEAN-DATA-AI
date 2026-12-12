document.addEventListener("DOMContentLoaded", () => {
  const panel = document.querySelector("[data-download-panel]");
  if (!panel) return;

  const datasetSelect = document.getElementById("downloadDatasetSelect");
  const selectedName = document.getElementById("selectedDatasetName");
  const status = document.getElementById("downloadStatus");
  const downloadButtons = panel.querySelectorAll("[data-download-format]");
  const reportButton = panel.querySelector("[data-report-button]");

  loadDatasets();

  datasetSelect.addEventListener("change", () => {
    const option = datasetSelect.options[datasetSelect.selectedIndex];
    selectedName.textContent = datasetSelect.value
      ? option.textContent
      : "No dataset selected";
    const enabled = Boolean(datasetSelect.value);
    downloadButtons.forEach((button) => button.disabled = !enabled);
    reportButton.disabled = !enabled;
    status.className = "download-status";
    status.textContent = enabled
      ? "Dataset selected. Cleaned downloads require a cleaned dataset."
      : "Select a dataset to enable downloads.";
  });

  downloadButtons.forEach((button) => {
    button.addEventListener("click", () => {
      downloadFile(button.dataset.downloadFormat, false);
    });
  });
  reportButton.addEventListener("click", () => downloadFile("pdf", true));

  async function loadDatasets() {
    try {
      const response = await fetch("/api/datasets");
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.message || "Could not load datasets.");
      datasetSelect.innerHTML = '<option value="">Select a dataset</option>';
      payload.data.forEach((dataset) => {
        if (dataset.cleaned) return;
        const option = document.createElement("option");
        option.value = dataset.datasetId;
        option.textContent = dataset.fileName;
        datasetSelect.appendChild(option);
      });
    } catch (error) {
      status.className = "download-status error";
      status.textContent = error.message;
    }
  }

  async function downloadFile(format, report) {
    const datasetId = datasetSelect.value;
    if (!datasetId) return;
    const buttons = Array.from(downloadButtons).concat(reportButton);
    buttons.forEach((button) => button.disabled = true);
    status.className = "download-status loading";
    status.textContent = report ? "Generating PDF report..." : "Preparing cleaned dataset...";

    try {
      const url = report
        ? `/api/datasets/${encodeURIComponent(datasetId)}/report/pdf`
        : `/api/datasets/${encodeURIComponent(datasetId)}/cleaned/download?format=${encodeURIComponent(format)}`;
      const response = await fetch(url);
      if (!response.ok) {
        let message = report ? "PDF report generation failed." : "Cleaned dataset download failed.";
        try {
          const payload = await response.json();
          if (payload.message) message = payload.message;
        } catch (_) {
          // The server returned no JSON error body.
        }
        throw new Error(message);
      }
      const blob = await response.blob();
      const filename = filenameFromHeader(response.headers.get("Content-Disposition"))
        || (report ? "quality-report.pdf" : "cleaned_dataset." + format);
      const link = document.createElement("a");
      link.href = URL.createObjectURL(blob);
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      link.remove();
      URL.revokeObjectURL(link.href);
      status.className = "download-status success";
      status.textContent = report
        ? "PDF report downloaded successfully."
        : "Cleaned dataset downloaded successfully.";
    } catch (error) {
      status.className = "download-status error";
      status.textContent = error.message;
    } finally {
      const enabled = Boolean(datasetSelect.value);
      buttons.forEach((button) => button.disabled = !enabled);
    }
  }

  function filenameFromHeader(header) {
    if (!header) return "";
    const match = header.match(/filename="?([^";]+)"?/i);
    return match ? match[1] : "";
  }
});
