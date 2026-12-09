(() => {
  let authToken = localStorage.getItem("pw_auth_token") || "";
  let currentUserId = "";
  let cachedState = null;

  const $ = (id) => document.getElementById(id);

  function showAuthScreen(message = "") {
    $("authScreen").classList.remove("hidden");
    $("appHeader").classList.add("hidden");
    $("appMain").classList.add("hidden");
    const err = $("authError");
    if (message) {
      err.textContent = message;
      err.classList.remove("hidden");
    } else {
      err.classList.add("hidden");
    }
  }

  function showAppScreen() {
    $("authScreen").classList.add("hidden");
    $("appHeader").classList.remove("hidden");
    $("appMain").classList.remove("hidden");
  }

  function clearSession(msg = "") {
    authToken = "";
    currentUserId = "";
    cachedState = null;
    localStorage.removeItem("pw_auth_token");
    if ($("subChatMessages")) {
      $("subChatMessages").innerHTML = `<div class="chat-msg ai">Hello! Ask me anything about your recurring subscriptions, usage limits, or bills.</div>`;
    }
    showAuthScreen(msg);
  }

  async function apiFetch(url, options = {}) {
    const headers = Object.assign({}, options.headers || {});
    if (authToken) {
      headers["X-Auth-Token"] = authToken;
    }
    const res = await fetch(url, Object.assign({}, options, { headers }));
    if (res.status === 401 && url !== "/api/login" && url !== "/api/register") {
      clearSession("Your session expired. Please sign in again.");
    }
    return res;
  }

  function formatRM(value) {
    const num = Number(value) || 0;
    const sign = num < 0 ? "-" : "";
    return `${sign}RM ${Math.abs(num).toFixed(2)}`;
  }

  function showAlert(kind, tag, message) {
    const banner = $("alertBanner");
    banner.className = `alert-banner ${kind}`;
    $("alertTag").textContent = tag;
    $("alertMessage").textContent = message;
  }

  function hideAlert() {
    $("alertBanner").classList.add("hidden");
  }

  function setActiveType(type) {
    $("txType").value = type;
    document.querySelectorAll(".type-tab").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.type === type);
    });

    $("incomeFields").classList.toggle("hidden", type !== "INCOME");
    $("expenseFields").classList.toggle("hidden", type === "INCOME");
    $("recurringFields").classList.toggle("hidden", type !== "RECURRING");

    if (type === "INCOME") {
      $("txCategory").value = "Allowance";
    } else if (type === "RECURRING") {
      $("txCategory").value = "Utilities";
    } else if ($("txCategory").value === "Allowance" || $("txCategory").value === "Part-Time") {
      $("txCategory").value = "Food";
    }
  }

  async function loadState() {
    if (!authToken) {
      showAuthScreen();
      return;
    }
    const res = await apiFetch("/api/state");
    if (!res.ok) return;
    const data = await res.json();
    cachedState = data;

    if (data.activeUser) {
      currentUserId = data.activeUser.userId;
      if ($("activeUserBadge")) {
        $("activeUserBadge").textContent = `${data.activeUser.name} (${data.activeUser.userId})`;
      }
    }
    showAppScreen();

    const txCount = Array.isArray(data.transactions) ? data.transactions.length : 0;
    $("storageStatusText").textContent = `${txCount} ${txCount === 1 ? "record" : "records"}`;

    const isAdmin = data.activeUser && data.activeUser.role === "ADMIN";
    $("studentView").classList.toggle("hidden", isAdmin);
    $("adminView").classList.toggle("hidden", !isAdmin);

    if (isAdmin) {
      await loadAdminSummary();
    } else {
      renderStudentDashboard(data);
      await Promise.all([loadAiAdvice(), loadSubscriptions(), loadInvoices()]);
    }
  }

  function renderStudentDashboard(data) {
    const s = data.summary;
    $("kpiBalance").textContent = formatRM(s.balance);
    $("kpiIncome").textContent = formatRM(s.totalIncome);
    $("kpiExpense").textContent = formatRM(s.totalExpense);
    $("kpiRecurringMeta").textContent = `Recurring projection: ${formatRM(s.recurringAnnual)}/yr`;

    const pct = s.monthlyBudget > 0 ? Math.round((s.totalExpense / s.monthlyBudget) * 100) : 0;
    $("kpiBudgetUsage").textContent = `${pct}%`;
    $("kpiBudgetMeta").textContent = `${formatRM(s.totalExpense)} / ${formatRM(s.monthlyBudget)}`;

    const bar = $("budgetProgressBar");
    bar.style.width = `${Math.min(100, pct)}%`;
    bar.className = "progress-fill" + (pct >= 100 ? " danger" : pct >= 75 ? " warn" : "");

    const badge = $("strictBadge");
    badge.textContent = s.strictBudgetMode ? "Strict: ON" : "Strict: OFF";
    badge.className = "mode-badge" + (s.strictBudgetMode ? "" : " off");

    $("budgetInput").value = Number(s.monthlyBudget).toFixed(2);
    $("strictModeCheckbox").checked = Boolean(s.strictBudgetMode);

    renderCategories(data.categories, s.totalExpense);
    renderTransactionsTable(data.transactions);
  }

  function renderCategories(categories, totalExpense) {
    const wrap = $("categoryBars");
    wrap.innerHTML = "";
    if (!categories || categories.length === 0) {
      wrap.innerHTML = `<p class="helper-text">No expense records yet.</p>`;
      return;
    }
    const maxVal = Math.max(...categories.map((c) => c.total), 1);
    categories.forEach((c) => {
      const share = totalExpense > 0 ? Math.round((c.total / totalExpense) * 100) : 0;
      const widthPct = Math.max(6, Math.round((c.total / maxVal) * 100));
      const row = document.createElement("div");
      row.className = "cat-row";
      row.innerHTML = `
        <div class="cat-top">
          <strong>${escapeHtml(c.category)} <span class="tx-meta">(${c.count} items)</span></strong>
          <span>${formatRM(c.total)} (${share}%)</span>
        </div>
        <div class="cat-bar-bg">
          <div class="cat-bar-fill" style="width:${widthPct}%"></div>
        </div>`;
      wrap.appendChild(row);
    });
  }

  function renderTransactionsTable(transactions) {
    const tbody = $("txTableBody");
    const typeFilter = $("filterType").value;
    const query = $("searchInput").value.trim().toLowerCase();

    const filtered = transactions.filter((t) => {
      if (typeFilter !== "ALL" && t.type !== typeFilter) return false;
      if (query) {
        const hay = `${t.id} ${t.category} ${t.description} ${t.badge}`.toLowerCase();
        if (!hay.includes(query)) return false;
      }
      return true;
    });

    tbody.innerHTML = "";
    if (filtered.length === 0) {
      tbody.innerHTML = `<tr><td colspan="6" style="text-align:center;color:#64748b;padding:20px;">No matching transactions.</td></tr>`;
      return;
    }

    filtered.forEach((t) => {
      const tr = document.createElement("tr");
      const signPrefix = t.signedAmount >= 0 ? "+" : "-";
      const amtClass = t.signedAmount >= 0 ? "text-income" : "text-expense";
      tr.innerHTML = `
        <td><code>${escapeHtml(t.id)}</code></td>
        <td>${escapeHtml(t.date)}</td>
        <td><span class="badge badge-${escapeHtml(t.type)}">${escapeHtml(t.type)}</span></td>
        <td>
          <div class="tx-desc">${escapeHtml(t.description)}</div>
          <div class="tx-meta">${escapeHtml(t.category)} · ${escapeHtml(t.badge)}</div>
        </td>
        <td class="num-col ${amtClass}"><strong>${signPrefix}${formatRM(t.amount)}</strong></td>
        <td class="action-col">
          <button type="button" class="btn-delete" data-del-id="${escapeHtml(t.id)}">Delete</button>
        </td>`;
      tbody.appendChild(tr);
    });

    tbody.querySelectorAll("[data-del-id]").forEach((btn) => {
      btn.addEventListener("click", () => deleteTransaction(btn.dataset.delId));
    });
  }

  async function loadAiAdvice() {
    const res = await apiFetch("/api/ai-advice");
    if (!res.ok) return;
    const data = await res.json();
    if (data.error) return;

    $("aiModeLabel").textContent = data.mode;
    $("aiHealthScore").textContent = `${data.healthScore}/100`;
    $("aiSummaryText").textContent = data.summary;

    const flagsEl = $("aiFlagsList");
    flagsEl.innerHTML = "";
    if (!data.flaggedExpenses || data.flaggedExpenses.length === 0) {
      flagsEl.innerHTML = `<li>No unusual expense spikes detected right now.</li>`;
    } else {
      data.flaggedExpenses.forEach((f) => {
        const li = document.createElement("li");
        li.textContent = f;
        flagsEl.appendChild(li);
      });
    }

    const tipsEl = $("aiTipsList");
    tipsEl.innerHTML = "";
    (data.savingsTips || []).forEach((tip) => {
      const li = document.createElement("li");
      li.textContent = tip;
      tipsEl.appendChild(li);
    });
  }

  async function loadFilePreviews() {
    if (!$("transactionsFilePreview") && !$("subsFilePreview")) return;
    const res = await fetch("/api/files/preview");
    const data = await res.json();
    if ($("transactionsFilePreview")) $("transactionsFilePreview").textContent = data.transactionsTxt || "";
    if ($("usersFilePreview")) $("usersFilePreview").textContent = data.usersTxt || "";
    if ($("subsFilePreview")) {
      $("subsFilePreview").textContent = data.subscriptionsTxt || "(empty)";
    }
    if ($("invoicesFilePreview")) {
      $("invoicesFilePreview").textContent = data.invoicesTxt || "(empty)";
    }
  }

  // =========================================================================
  // INTEGRATED TEAMMATE MODULE: RECURRING BILLS & SUBSCRIPTIONS
  // =========================================================================
  function setActiveModule(mod) {
    const isSubs = mod === "subscriptions";
    $("budgetModule").classList.toggle("hidden", isSubs);
    $("subscriptionsModule").classList.toggle("hidden", !isSubs);
    $("tabBudgetBtn").classList.toggle("active", !isSubs);
    $("tabSubsBtn").classList.toggle("active", isSubs);
  }

  async function loadSubscriptions() {
    if (!$("subTableBody")) return;
    const res = await apiFetch("/api/subscriptions");
    if (!res.ok) return;
    const list = await res.json();

    $("navSubsCount").textContent = list.length;
    $("subKpiCount").textContent = list.length;

    let totalBill = 0;
    let totalBase = 0;
    let overCount = 0;
    const tbody = $("subTableBody");
    tbody.innerHTML = "";

    if (list.length === 0) {
      tbody.innerHTML = `<tr><td colspan="7" style="text-align:center;color:#76676a;padding:20px;">No subscriptions yet. Add one on the left!</td></tr>`;
    } else {
      list.forEach((s) => {
        totalBase += Number(s.price) || 0;
        totalBill += Number(s.currentBill) || 0;
        const isOver = s.usage > s.usageLimit;
        if (isOver) overCount++;
        const pct = s.usageLimit > 0 ? Math.min(100, Math.round((s.usage / s.usageLimit) * 100)) : 0;

        const tr = document.createElement("tr");
        tr.innerHTML = `
          <td><code>#${escapeHtml(s.id)}</code></td>
          <td><div class="tx-desc">${escapeHtml(s.name)}</div></td>
          <td><span class="badge badge-RECURRING">${escapeHtml(s.plan)}</span></td>
          <td class="num-col">${formatRM(s.price)}</td>
          <td class="usage-cell">
            <div class="usage-label">
              <span>${s.usage} / ${s.usageLimit}</span>
              ${isOver ? '<span class="over-badge">OVER LIMIT</span>' : ""}
            </div>
            <div class="usage-track">
              <div class="usage-fill ${isOver ? "over" : ""}" style="width:${pct}%"></div>
            </div>
          </td>
          <td class="num-col ${isOver ? "text-expense" : ""}"><strong>${formatRM(s.currentBill)}</strong></td>
          <td class="action-col">
            <div class="row-actions">
              <button type="button" class="btn-bill-sm" data-bill-sub="${s.id}">Bill</button>
              <button type="button" class="btn-delete" data-del-sub="${s.id}">Delete</button>
            </div>
          </td>`;
        tbody.appendChild(tr);
      });
    }

    $("subKpiTotalBill").textContent = formatRM(totalBill);
    $("subKpiBaseMeta").textContent = `Base: ${formatRM(totalBase)} + Overage: ${formatRM(Math.max(0, totalBill - totalBase))}`;
    $("subKpiOverLimit").textContent = overCount;

    tbody.querySelectorAll("[data-bill-sub]").forEach((btn) => {
      btn.addEventListener("click", () => generateSubscriptionBill(btn.dataset.billSub));
    });
    tbody.querySelectorAll("[data-del-sub]").forEach((btn) => {
      btn.addEventListener("click", () => deleteSubscriptionById(btn.dataset.delSub));
    });
  }

  async function loadInvoices() {
    if (!$("subInvoiceBody")) return;
    const res = await apiFetch("/api/invoices");
    if (!res.ok) return;
    const list = await res.json();
    $("subKpiInvoices").textContent = list.length;

    const tbody = $("subInvoiceBody");
    tbody.innerHTML = "";
    if (list.length === 0) {
      tbody.innerHTML = `<tr><td colspan="4" style="text-align:center;color:#76676a;padding:20px;">No invoices generated yet.</td></tr>`;
      return;
    }
    list.forEach((inv) => {
      const tr = document.createElement("tr");
      tr.innerHTML = `
        <td><code>INV-${escapeHtml(inv.id)}</code></td>
        <td><code>#${escapeHtml(inv.subscriptionId)}</code></td>
        <td><strong>${escapeHtml(inv.name)}</strong></td>
        <td class="num-col text-expense"><strong>${formatRM(inv.amount)}</strong></td>`;
      tbody.appendChild(tr);
    });
  }

  async function deleteSubscriptionById(id) {
    const res = await apiFetch(`/api/subscriptions?id=${encodeURIComponent(id)}`, { method: "DELETE" });
    const data = await res.json();
    if (!res.ok || data.error) {
      showAlert("error", data.exception || "SubscriptionNotFoundException", data.message);
      return;
    }
    showAlert("success", "DELETED", data.message);
    await loadSubscriptions();
  }

  async function generateSubscriptionBill(id) {
    const syncToBudget = $("subSyncBudgetCheckbox") ? $("subSyncBudgetCheckbox").checked : false;
    const body = new URLSearchParams({
      id: String(id),
      syncToBudget: String(syncToBudget),
    });
    const res = await apiFetch("/api/bill", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: body.toString(),
    });
    const data = await res.json();
    if (!res.ok || data.error) {
      showAlert("error", data.exception || "SubscriptionNotFoundException", data.message);
      return;
    }
    showAlert("success", "INVOICE GENERATED", data.message);
    await loadState();
  }

  async function askBillingAi(question) {
    const q = question.trim();
    if (!q) return;
    const chat = $("subChatMessages");

    const userMsg = document.createElement("div");
    userMsg.className = "chat-msg user";
    userMsg.textContent = q;
    chat.appendChild(userMsg);

    const loading = document.createElement("div");
    loading.className = "chat-msg ai";
    loading.textContent = "Thinking...";
    chat.appendChild(loading);
    chat.scrollTop = chat.scrollHeight;

    try {
      const res = await apiFetch("/api/ai", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: new URLSearchParams({ prompt: q }).toString(),
      });
      const data = await res.json();
      if (data.mode && $("subAiModeLabel")) {
        $("subAiModeLabel").textContent = `AI Assistant · ${data.mode}`;
      }
      loading.textContent = res.ok && data.answer ? data.answer : (data.message || "AI request failed.");
    } catch (_) {
      loading.textContent = "Unable to connect to AI billing assistant.";
    }
    chat.scrollTop = chat.scrollHeight;
  }

  async function loadAdminSummary() {
    const res = await apiFetch("/api/admin/summary");
    if (!res.ok) return;
    const data = await res.json();

    $("adminStudentCount").textContent = data.studentCount;
    $("adminTxCount").textContent = data.totalTransactions;
    $("adminCampusIncome").textContent = formatRM(data.campusIncome);
    $("adminCampusExpense").textContent = formatRM(data.campusExpense);
    $("adminReportPreview").textContent = data.reportContent;

    const tbody = $("adminStudentsBody");
    tbody.innerHTML = "";
    (data.students || []).forEach((s) => {
      const tr = document.createElement("tr");
      tr.innerHTML = `
        <td><strong>${escapeHtml(s.name)}</strong><div class="tx-meta">${escapeHtml(s.userId)} · Strict: ${s.strictBudgetMode ? "ON" : "OFF"}</div></td>
        <td class="num-col">${formatRM(s.monthlyBudget)}</td>
        <td class="num-col text-income">${formatRM(s.totalIncome)}</td>
        <td class="num-col text-expense">${formatRM(s.totalExpense)}</td>
        <td class="num-col"><strong>${formatRM(s.balance)}</strong></td>`;
      tbody.appendChild(tr);
    });
  }

  async function submitTransaction(payload) {
    const body = new URLSearchParams(payload);
    const res = await apiFetch("/api/transactions", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: body.toString(),
    });
    const data = await res.json();
    if (!res.ok || data.error) {
      showAlert("error", data.exception || "JavaException", data.message || "Request rejected.");
      return false;
    }
    showAlert("success", "SAVED", data.message);
    await loadState();
    return true;
  }

  async function deleteTransaction(id) {
    const res = await apiFetch(`/api/transactions?id=${encodeURIComponent(id)}`, {
      method: "DELETE",
    });
    const data = await res.json();
    if (!res.ok || data.error) {
      showAlert("error", data.exception || "TransactionNotFoundException", data.message);
      return;
    }
    showAlert("success", "DELETED", data.message);
    await loadState();
  }

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  // Event wiring
  document.querySelectorAll(".type-tab").forEach((btn) => {
    btn.addEventListener("click", () => setActiveType(btn.dataset.type));
  });

  $("alertCloseBtn").addEventListener("click", hideAlert);

  if ($("userSelect")) {
    $("userSelect").addEventListener("change", (e) => {
      currentUserId = e.target.value;
      hideAlert();
      loadState();
    });
  }

  $("txForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const ok = await submitTransaction({
      type: $("txType").value,
      amount: $("txAmount").value,
      date: $("txDate").value,
      category: $("txCategory").value,
      description: $("txDescription").value,
      source: $("txSource").value,
      paymentMethod: $("txPaymentMethod").value,
      essential: String($("txEssential").checked),
      billingCycle: $("txBillingCycle").value,
    });
    if (ok) {
      $("txAmount").value = "";
      $("txDescription").value = "";
    }
  });

  $("budgetForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const body = new URLSearchParams({
      monthlyBudget: $("budgetInput").value,
      strictBudgetMode: String($("strictModeCheckbox").checked),
    });
    const res = await apiFetch("/api/budget", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: body.toString(),
    });
    const data = await res.json();
    if (!res.ok || data.error) {
      showAlert("error", data.exception || "InvalidAmountException", data.message);
      return;
    }
    showAlert("success", "BUDGET UPDATED", data.message);
    await loadState();
  });

  $("filterType").addEventListener("change", () => {
    if (cachedState) renderTransactionsTable(cachedState.transactions);
  });
  $("searchInput").addEventListener("input", () => {
    if (cachedState) renderTransactionsTable(cachedState.transactions);
  });

  $("refreshAiBtn").addEventListener("click", async () => {
    await loadAiAdvice();
    showAlert("success", "AI ANALYZED", "AI Financial Advisor refreshed unusual expense flags and savings tips.");
  });

  if ($("refreshFilesBtn")) {
    $("refreshFilesBtn").addEventListener("click", loadFilePreviews);
  }
  if ($("exportReportBtn")) {
    $("exportReportBtn").addEventListener("click", async () => {
      await loadAdminSummary();
      showAlert("success", "EXPORTED", "Admin summary report regenerated.");
    });
  }

  // New Student Profile Modal
  function openNewProfileModal() {
    $("newProfileModal").classList.remove("hidden");
    $("newStudentName").focus();
  }

  function closeNewProfileModal() {
    $("newProfileModal").classList.add("hidden");
  }

  if ($("openNewProfileBtn")) {
    $("openNewProfileBtn").addEventListener("click", openNewProfileModal);
  }
  if ($("closeNewProfileBtn")) {
    $("closeNewProfileBtn").addEventListener("click", closeNewProfileModal);
    $("cancelNewProfileBtn").addEventListener("click", closeNewProfileModal);
    $("newProfileModal").addEventListener("click", (e) => {
      if (e.target === $("newProfileModal")) closeNewProfileModal();
    });
  }

  // Private Auth Screen Tabs, Sign In, Register, Demo & Sign Out
  function setAuthTab(mode) {
    const isUp = mode === "signup";
    $("tabSignInBtn").classList.toggle("active", !isUp);
    $("tabSignUpBtn").classList.toggle("active", isUp);
    $("loginForm").classList.toggle("hidden", isUp);
    $("registerForm").classList.toggle("hidden", !isUp);
    $("authError").classList.add("hidden");
  }

  if ($("tabSignInBtn")) {
    $("tabSignInBtn").addEventListener("click", () => setAuthTab("signin"));
    $("tabSignUpBtn").addEventListener("click", () => setAuthTab("signup"));
  }

  async function doLogin(identifier, password) {
    $("authError").classList.add("hidden");
    try {
      const res = await fetch("/api/login", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: new URLSearchParams({ identifier, password }).toString(),
      });
      const data = await res.json();
      if (!res.ok || data.error || !data.token) {
        $("authError").textContent = data.message || "Invalid account name/ID or password.";
        $("authError").classList.remove("hidden");
        return;
      }
      authToken = data.token;
      localStorage.setItem("pw_auth_token", authToken);
      $("loginForm").reset();
      hideAlert();
      setActiveModule("budget");
      await loadState();
    } catch (_) {
      $("authError").textContent = "Unable to connect to the server.";
      $("authError").classList.remove("hidden");
    }
  }

  if ($("loginForm")) {
    $("loginForm").addEventListener("submit", async (e) => {
      e.preventDefault();
      await doLogin($("loginIdentifier").value.trim(), $("loginPassword").value);
    });
  }

  if ($("tryDemoBtn")) {
    $("tryDemoBtn").addEventListener("click", async () => {
      await doLogin("U001", "1234");
    });
  }

  if ($("registerForm")) {
    $("registerForm").addEventListener("submit", async (e) => {
      e.preventDefault();
      $("authError").classList.add("hidden");
      try {
        const res = await fetch("/api/register", {
          method: "POST",
          headers: { "Content-Type": "application/x-www-form-urlencoded" },
          body: new URLSearchParams({
            name: $("regName").value.trim(),
            password: $("regPassword").value,
            monthlyBudget: $("regBudget").value,
            strictBudgetMode: String($("regStrict").checked),
          }).toString(),
        });
        const data = await res.json();
        if (!res.ok || data.error || !data.token) {
          $("authError").textContent = data.message || "Could not create account.";
          $("authError").classList.remove("hidden");
          return;
        }
        authToken = data.token;
        localStorage.setItem("pw_auth_token", authToken);
        $("registerForm").reset();
        $("regBudget").value = "800.00";
        setActiveModule("budget");
        await loadState();
        showAlert("success", "WELCOME", data.message);
      } catch (_) {
        $("authError").textContent = "Unable to connect to the server.";
        $("authError").classList.remove("hidden");
      }
    });
  }

  if ($("logoutBtn")) {
    $("logoutBtn").addEventListener("click", async () => {
      try {
        await apiFetch("/api/logout", { method: "POST" });
      } catch (_) {
        // ignore network errors on logout
      }
      clearSession();
    });
  }

  $("newProfileForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const body = new URLSearchParams({
      name: $("newStudentName").value,
      monthlyBudget: $("newStudentBudget").value,
      strictBudgetMode: String($("newStudentStrict").checked),
    });
    try {
      const res = await fetch("/api/users", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: body.toString(),
      });
      const text = await res.text();
      let data = null;
      try {
        data = JSON.parse(text);
      } catch (_) {
        closeNewProfileModal();
        showAlert(
          "error",
          "RESTART SERVER",
          "Your server on this port is still running older Java classes. Stop it (Ctrl+C) and run 'java -cp out server.AppServer 8086' again, or open http://localhost:8085."
        );
        return;
      }
      if (!res.ok || data.error) {
        closeNewProfileModal();
        showAlert("error", data.exception || "InvalidDataFormatException", data.message || "Could not create profile.");
        return;
      }
      closeNewProfileModal();
      $("newStudentName").value = "";
      if (data.user && data.user.userId) {
        currentUserId = data.user.userId;
      }
      showAlert("success", "PROFILE CREATED", data.message);
      await loadState();
    } catch (_) {
      closeNewProfileModal();
      showAlert("error", "CONNECTION ERROR", "Could not reach the Java backend server.");
    }
  });

  if ($("demoInvalidAmount")) {
    $("demoInvalidAmount").addEventListener("click", () => {
      submitTransaction({
        userId: currentUserId,
        type: "EXPENSE",
        amount: "-25",
        date: "2026-12-03",
        category: "Food",
        description: "Intentional negative test",
        paymentMethod: "QRPay",
        essential: "false",
      });
    });
  }

  if ($("demoBudgetExceeded")) {
    $("demoBudgetExceeded").addEventListener("click", () => {
      submitTransaction({
        userId: currentUserId,
        type: "EXPENSE",
        amount: "950",
        date: "2026-12-03",
        category: "Shopping",
        description: "New Mechanical Keyboard (Exceeds Budget Cap)",
        paymentMethod: "Debit Card",
        essential: "false",
      });
    });
  }

  if ($("demoNotFound")) {
    $("demoNotFound").addEventListener("click", () => {
      deleteTransaction("T999");
    });
  }

  if ($("demoInvalidDate")) {
    $("demoInvalidDate").addEventListener("click", () => {
      submitTransaction({
        userId: currentUserId,
        type: "EXPENSE",
        amount: "15.00",
        date: "03/12/2026",
        category: "Food",
        description: "Bad date format demo",
        paymentMethod: "Cash",
        essential: "true",
      });
    });
  }

  // Module tabs & Subscriptions event wiring
  if ($("tabBudgetBtn")) {
    $("tabBudgetBtn").addEventListener("click", () => setActiveModule("budget"));
    $("tabSubsBtn").addEventListener("click", () => setActiveModule("subscriptions"));
  }

  if ($("subForm")) {
    $("subForm").addEventListener("submit", async (e) => {
      e.preventDefault();
      const body = new URLSearchParams({
        name: $("subName").value,
        plan: $("subPlan").value,
        price: $("subPrice").value,
        usageLimit: $("subLimit").value,
      });
      const res = await apiFetch("/api/subscriptions", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: body.toString(),
      });
      const data = await res.json();
      if (!res.ok || data.error) {
        showAlert("error", data.exception || "InvalidDataFormatException", data.message);
        return;
      }
      $("subForm").reset();
      showAlert("success", "SUBSCRIPTION ADDED", data.message);
      await loadSubscriptions();
    });
  }

  if ($("subUsageForm")) {
    $("subUsageForm").addEventListener("submit", async (e) => {
      e.preventDefault();
      const body = new URLSearchParams({
        id: $("subUsageId").value,
        amount: $("subUsageAmount").value,
      });
      const res = await apiFetch("/api/usage", {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: body.toString(),
      });
      const data = await res.json();
      if (!res.ok || data.error) {
        showAlert("error", data.exception || "InvalidAmountException", data.message);
        return;
      }
      $("subUsageForm").reset();
      showAlert("success", "USAGE UPDATED", data.message);
      await loadSubscriptions();
    });
  }

  if ($("subBillForm")) {
    $("subBillForm").addEventListener("submit", async (e) => {
      e.preventDefault();
      await generateSubscriptionBill($("subBillId").value.trim());
      $("subBillId").value = "";
    });
  }

  if ($("subAiForm")) {
    $("subAiForm").addEventListener("submit", async (e) => {
      e.preventDefault();
      const q = $("subAiQuestion").value;
      $("subAiQuestion").value = "";
      await askBillingAi(q);
    });
  }

  document.querySelectorAll(".quick-prompt-btn").forEach((btn) => {
    btn.addEventListener("click", () => askBillingAi(btn.dataset.prompt));
  });

  if ($("refreshSubFilesBtn")) {
    $("refreshSubFilesBtn").addEventListener("click", loadFilePreviews);
  }

  // Boot
  loadState();
})();
