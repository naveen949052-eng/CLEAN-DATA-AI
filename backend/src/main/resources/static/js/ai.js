document.addEventListener("DOMContentLoaded", () => {
  const datasetSelect = document.getElementById("datasetSelect");
  const explainButton = document.getElementById("explainDatasetButton");
  const recommendationsButton = document.getElementById("recommendationsButton");
  const cleanedButton = document.getElementById("cleanedExplanationButton");
  const sendButton = document.getElementById("sendMessageButton");
  const chatInput = document.getElementById("chatInput");
  const chatForm = document.getElementById("chatForm");
  const chatMessages = document.getElementById("chatMessages");
  const aiStatus = document.getElementById("aiStatus");

  async function loadDatasets() {
    try {
      const response = await fetch("/api/datasets");
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.message || "Could not load datasets.");
      datasetSelect.innerHTML = "";
      if (!payload.data.length) {
        datasetSelect.innerHTML = '<option value="">No uploaded datasets</option>';
        return;
      }
      payload.data.forEach((dataset) => {
        const option = document.createElement("option");
        option.value = dataset.datasetId;
        option.textContent = `${dataset.fileName} · ${dataset.totalRows} rows`;
        option.dataset.cleaned = String(dataset.cleaned);
        datasetSelect.appendChild(option);
      });
      updateDatasetControls();
    } catch (error) {
      aiStatus.textContent = "Could not load datasets";
      aiStatus.className = "ai-status ai-error";
      datasetSelect.innerHTML = '<option value="">No uploaded datasets</option>';
    }
  }

  function updateDatasetControls() {
    const selected = Boolean(datasetSelect.value);
    explainButton.disabled = !selected;
    recommendationsButton.disabled = !selected;
    const selectedOption = datasetSelect.options[datasetSelect.selectedIndex];
    cleanedButton.disabled = !selected || !selectedOption || selectedOption.dataset.cleaned !== "true";
    sendButton.disabled = !selected;
  }

  datasetSelect.addEventListener("change", updateDatasetControls);

  function addMessage(type, text) {
    const message = document.createElement("div");
    message.className = "chat-message " + (type === "user" ? "user-message" : "ai-message");
    const span = document.createElement("span");
    span.textContent = text;
    message.appendChild(span);
    chatMessages.appendChild(message);
    chatMessages.scrollTop = chatMessages.scrollHeight;
  }

  async function callAi(path, options, loadingText) {
    const datasetId = datasetSelect.value;
    if (!datasetId) return;
    aiStatus.textContent = loadingText;
    aiStatus.className = "ai-status ai-loading";
    try {
      const response = await fetch(`/api/ai/datasets/${encodeURIComponent(datasetId)}${path}`, options);
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.message || "The AI assistant is unavailable.");
      addMessage("ai", payload.data.message);
      aiStatus.textContent = "Response ready";
      aiStatus.className = "ai-status ai-success";
    } catch (error) {
      addMessage("ai", "AI assistant error: " + error.message);
      aiStatus.textContent = "Unavailable";
      aiStatus.className = "ai-status ai-error";
    }
  }

  explainButton.addEventListener("click", () => {
    addMessage("user", "Explain this dataset.");
    callAi("/explain", { method: "POST" }, "Explaining dataset...");
  });

  recommendationsButton.addEventListener("click", () => {
    addMessage("user", "Suggest the best cleaning strategy.");
    callAi("/recommendations", { method: "POST" }, "Preparing recommendations...");
  });

  cleanedButton.addEventListener("click", () => {
    addMessage("user", "Explain my cleaned dataset.");
    callAi("/cleaned-explanation", { method: "POST" }, "Checking cleaned results...");
  });

  chatForm.addEventListener("submit", (event) => {
    event.preventDefault();
    const message = chatInput.value.trim();
    if (!message || !datasetSelect.value) return;
    chatInput.value = "";
    addMessage("user", message);
    callAi("/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ message })
    }, "Thinking...");
  });

  document.querySelectorAll("[data-question]").forEach((button) => {
    button.addEventListener("click", () => {
      if (!datasetSelect.value) return;
      const question = button.dataset.question;
      chatInput.value = question;
      chatForm.requestSubmit();
    });
  });

  loadDatasets();

  const toggle = document.querySelector(".mobile-sidebar-toggle");
  const sidebar = document.querySelector(".sidebar");
  if (toggle && sidebar) {
    toggle.addEventListener("click", () => sidebar.classList.toggle("open"));
  }
});
