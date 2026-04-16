// ─────────────────────────────────────────────────────────────────────────────
// Auth helpers
// ─────────────────────────────────────────────────────────────────────────────

const TOKEN_KEY = "ant_token";

function getToken() { return localStorage.getItem(TOKEN_KEY); }
function setToken(t) { localStorage.setItem(TOKEN_KEY, t); }
function clearToken() { localStorage.removeItem(TOKEN_KEY); }

function authHeaders() {
  const t = getToken();
  return t ? { Authorization: `Bearer ${t}` } : {};
}

async function apiFetch(url, opts = {}) {
  const res = await fetch(url, {
    ...opts,
    headers: { ...(opts.headers || {}), ...authHeaders() },
  });
  if (res.status === 401) {
    clearToken();
    showLogin();
    throw new Error("Session expired — please sign in again.");
  }
  return res;
}

// ─────────────────────────────────────────────────────────────────────────────
// Login overlay
// ─────────────────────────────────────────────────────────────────────────────

const loginOverlay = document.getElementById("loginOverlay");
const loginError   = document.getElementById("loginError");

function showLogin() {
  loginOverlay.hidden = false;
}

function hideLogin() {
  loginOverlay.hidden = true;
  loginError.hidden = true;
}

async function doLogin() {
  const username = document.getElementById("loginUsername").value.trim();
  const password = document.getElementById("loginPassword").value;
  if (!username || !password) return;

  const btn = document.getElementById("loginBtn");
  btn.disabled = true;
  btn.textContent = "Signing in…";
  loginError.hidden = true;

  try {
    const res = await fetch("/auth/token", {
      method: "POST",
      headers: { "Content-Type": "application/x-www-form-urlencoded" },
      body: new URLSearchParams({ username, password }),
    });
    if (!res.ok) {
      const body = await res.json().catch(() => ({}));
      throw new Error(body.detail || `Login failed (${res.status})`);
    }
    const data = await res.json();
    setToken(data.access_token);
    hideLogin();
    await init();
  } catch (err) {
    loginError.textContent = err.message;
    loginError.hidden = false;
  } finally {
    btn.disabled = false;
    btn.textContent = "Sign In";
  }
}

document.getElementById("loginBtn").addEventListener("click", doLogin);
document.getElementById("loginPassword").addEventListener("keydown", (e) => {
  if (e.key === "Enter") doLogin();
});

document.getElementById("logoutBtn").addEventListener("click", () => {
  clearToken();
  showLogin();
  clearDashboard();
});

// ─────────────────────────────────────────────────────────────────────────────
// State + DOM refs
// ─────────────────────────────────────────────────────────────────────────────

const state = {
  items: [],
  stats: null,
  filteredItems: [],
};

const $ = (id) => document.getElementById(id);

const nodes = {
  refreshBtn:         $("refreshBtn"),
  totalMeasurements:  $("totalMeasurements"),
  connectedDevices:   $("connectedDevices"),
  operatorsCount:     $("operatorsCount"),
  networkTypesCount:  $("networkTypesCount"),
  operatorBadges:     $("operatorBadges"),
  networkBadges:      $("networkBadges"),
  measurementsBody:   $("measurementsBody"),
  resultsMeta:        $("resultsMeta"),
  searchInput:        $("searchInput"),
  deviceFilter:       $("deviceFilter"),
  modelFilter:        $("modelFilter"),
  networkFilter:      $("networkFilter"),
  operatorFilter:     $("operatorFilter"),
  sortBy:             $("sortBy"),
  sortDir:            $("sortDir"),
  chartDeviceSelect:  $("chartDeviceSelect"),
  chartHoursSelect:   $("chartHoursSelect"),
  chartEmpty:         $("chartEmpty"),
  exportBtn:          $("exportBtn"),
  autoRefreshToggle:  $("autoRefreshToggle"),
};

// ─────────────────────────────────────────────────────────────────────────────
// Formatters
// ─────────────────────────────────────────────────────────────────────────────

const formatNumber = (v) => (v ?? v === 0 ? Number(v).toLocaleString() : "—");
const formatDate = (iso) => {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "medium",
  }).format(d);
};
const formatValue = (v, digits = 2) => (v ?? v === 0 ? Number(v).toFixed(digits) : "—");

function escapeHtml(raw) {
  return String(raw)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

// ─────────────────────────────────────────────────────────────────────────────
// Data fetching
// ─────────────────────────────────────────────────────────────────────────────

async function fetchData() {
  const [statsRes, itemsRes] = await Promise.all([
    apiFetch("/stats/"),
    apiFetch("/cell-data/?limit=5000"),
  ]);

  if (!statsRes.ok) throw new Error(`Failed loading stats: ${statsRes.status}`);
  if (!itemsRes.ok) throw new Error(`Failed loading measurements: ${itemsRes.status}`);

  state.stats = await statsRes.json();
  const itemsPayload = await itemsRes.json();
  state.items = itemsPayload.items || [];
}

// ─────────────────────────────────────────────────────────────────────────────
// Stats rendering
// ─────────────────────────────────────────────────────────────────────────────

function renderStats() {
  const stats = state.stats;
  if (!stats) return;

  nodes.totalMeasurements.textContent = formatNumber(stats.total_measurements);
  nodes.connectedDevices.textContent  = formatNumber(stats.connected_devices);
  nodes.operatorsCount.textContent    = formatNumber(stats.per_operator?.length ?? 0);
  nodes.networkTypesCount.textContent = formatNumber(stats.per_network_type?.length ?? 0);

  nodes.networkBadges.innerHTML = (stats.per_network_type || [])
    .sort((a, b) => b.measurement_count - a.measurement_count)
    .map((it) => `<span class="badge">${escapeHtml(it.network_type)}: ${formatNumber(it.measurement_count)}</span>`)
    .join("") || '<span class="badge">No data</span>';

  nodes.operatorBadges.innerHTML = (stats.per_operator || [])
    .sort((a, b) => b.measurement_count - a.measurement_count)
    .map((it) => `<span class="badge">${escapeHtml(it.operator_name)}: ${formatNumber(it.measurement_count)}</span>`)
    .join("") || '<span class="badge">No data</span>';
}

// ─────────────────────────────────────────────────────────────────────────────
// Chart.js – signal over time
// ─────────────────────────────────────────────────────────────────────────────

let signalChart = null;

function initChart() {
  const ctx = document.getElementById("signalChart").getContext("2d");
  signalChart = new Chart(ctx, {
    type: "line",
    data: { datasets: [] },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      interaction: { mode: "index", intersect: false },
      plugins: {
        legend: { labels: { color: "#eef2ff" } },
        tooltip: { callbacks: { label: (ctx) => ` ${ctx.dataset.label}: ${ctx.parsed.y?.toFixed(1) ?? "—"}` } },
      },
      scales: {
        x: {
          type: "time",
          time: { tooltipFormat: "MMM d, HH:mm" },
          ticks: { color: "#9ea7c2", maxTicksLimit: 10 },
          grid:  { color: "rgba(255,255,255,0.07)" },
        },
        y: {
          ticks: { color: "#9ea7c2", callback: (v) => `${v} dBm` },
          grid:  { color: "rgba(255,255,255,0.07)" },
        },
      },
    },
  });
}

async function loadChart() {
  const deviceId = nodes.chartDeviceSelect.value;
  const hours    = nodes.chartHoursSelect.value;

  nodes.chartEmpty.hidden = true;

  if (!deviceId) {
    if (signalChart) { signalChart.data.datasets = []; signalChart.update(); }
    nodes.chartEmpty.hidden = false;
    nodes.chartEmpty.textContent = "Select a device to view signal history.";
    return;
  }

  try {
    const res = await apiFetch(`/cell-data/timeseries?device_id=${encodeURIComponent(deviceId)}&hours=${hours}`);
    if (!res.ok) {
      nodes.chartEmpty.hidden = false;
      nodes.chartEmpty.textContent = res.status === 403 ? "Access denied for this device." : `Error ${res.status}`;
      if (signalChart) { signalChart.data.datasets = []; signalChart.update(); }
      return;
    }
    const data = await res.json();
    const points = data.points || [];

    if (!points.length) {
      nodes.chartEmpty.hidden = false;
      nodes.chartEmpty.textContent = "No data for this device / time window.";
      if (signalChart) { signalChart.data.datasets = []; signalChart.update(); }
      return;
    }

    const signalData = points.map((p) => ({ x: new Date(p.timestamp), y: p.signal_power_dbm }));
    const snrData    = points.filter((p) => p.snr_db != null).map((p) => ({ x: new Date(p.timestamp), y: p.snr_db }));

    signalChart.data.datasets = [
      {
        label: "Signal Power (dBm)",
        data: signalData,
        borderColor: "#7c9cff",
        backgroundColor: "rgba(124,156,255,0.08)",
        fill: true,
        tension: 0.3,
        pointRadius: points.length > 200 ? 0 : 3,
      },
    ];
    if (snrData.length) {
      signalChart.data.datasets.push({
        label: "SNR (dB)",
        data: snrData,
        borderColor: "#30e7c0",
        backgroundColor: "rgba(48,231,192,0.05)",
        fill: false,
        tension: 0.3,
        pointRadius: points.length > 200 ? 0 : 3,
        yAxisID: "y",
      });
    }
    signalChart.update();
  } catch (err) {
    nodes.chartEmpty.hidden = false;
    nodes.chartEmpty.textContent = err.message || "Failed to load chart data.";
  }
}

function populateChartDeviceSelect() {
  const devices = [...new Set(state.items.map((it) => it.device_id).filter(Boolean))].sort();
  nodes.chartDeviceSelect.innerHTML =
    '<option value="">— select device —</option>' +
    devices.map((d) => `<option value="${escapeHtml(d)}">${escapeHtml(d)}</option>`).join("");
}

// ─────────────────────────────────────────────────────────────────────────────
// Filters + table
// ─────────────────────────────────────────────────────────────────────────────

function uniqueValues(items, key) {
  return [...new Set(items.map((it) => it[key]).filter(Boolean))].sort((a, b) => String(a).localeCompare(String(b)));
}

function populateFilters() {
  const fill = (select, values) => {
    select.innerHTML =
      '<option value="">All</option>' +
      values.map((v) => `<option value="${escapeHtml(String(v))}">${escapeHtml(String(v))}</option>`).join("");
  };
  fill(nodes.deviceFilter,   uniqueValues(state.items, "device_id"));
  fill(nodes.modelFilter,    uniqueValues(state.items, "device_model"));
  fill(nodes.networkFilter,  uniqueValues(state.items, "network_type"));
  fill(nodes.operatorFilter, uniqueValues(state.items, "operator_name"));
}

function applyView() {
  const search   = nodes.searchInput.value.trim().toLowerCase();
  const deviceId = nodes.deviceFilter.value;
  const model    = nodes.modelFilter.value;
  const network  = nodes.networkFilter.value;
  const operator = nodes.operatorFilter.value;
  const sortBy   = nodes.sortBy.value;
  const sortDir  = nodes.sortDir.value;

  let filtered = state.items.filter((item) => {
    if (deviceId && (item.device_id || "")    !== deviceId) return false;
    if (model    && (item.device_model || "")  !== model)    return false;
    if (network  && (item.network_type || "")  !== network)  return false;
    if (operator && (item.operator_name || "") !== operator) return false;
    if (!search) return true;
    const blob = [item.device_id, item.device_model, item.operator_name, item.mcc_mnc,
                  item.network_type, item.frequency_band, item.cell_id, item.signal_power_dbm, item.snr_db]
      .filter((v) => v != null).join(" ").toLowerCase();
    return blob.includes(search);
  });

  filtered.sort((a, b) => compareValues(a[sortBy], b[sortBy], sortDir));
  state.filteredItems = filtered;
  renderTable();
}

function compareValues(a, b, dir) {
  const d = dir === "asc" ? 1 : -1;
  if (a == null) return 1;
  if (b == null) return -1;
  const da = Date.parse(a), db = Date.parse(b);
  if (!Number.isNaN(da) && !Number.isNaN(db)) return (da - db) * d;
  if (typeof a === "number" && typeof b === "number") return (a - b) * d;
  return String(a).localeCompare(String(b)) * d;
}

function renderTable() {
  const items = state.filteredItems;
  nodes.resultsMeta.textContent = `${formatNumber(items.length)} visible / ${formatNumber(state.items.length)} loaded`;

  if (!items.length) {
    const tpl = document.getElementById("emptyRowTpl");
    nodes.measurementsBody.innerHTML = "";
    nodes.measurementsBody.appendChild(tpl.content.cloneNode(true));
    return;
  }

  nodes.measurementsBody.innerHTML = items.map((it) => `
    <tr>
      <td>${escapeHtml(formatDate(it.measured_at))}</td>
      <td>${escapeHtml(it.device_id || "—")}</td>
      <td>${escapeHtml(it.device_model || "—")}</td>
      <td>${escapeHtml(it.operator_name || "—")}</td>
      <td>${escapeHtml(it.network_type || "—")}</td>
      <td>${escapeHtml(formatValue(it.signal_power_dbm, 1))}</td>
      <td>${escapeHtml(formatValue(it.snr_db, 1))}</td>
      <td>${escapeHtml(it.frequency_band || "—")}</td>
      <td>${escapeHtml(it.cell_id || "—")}</td>
    </tr>
  `).join("");
}

// ─────────────────────────────────────────────────────────────────────────────
// CSV Export
// ─────────────────────────────────────────────────────────────────────────────

nodes.exportBtn.addEventListener("click", () => {
  const token = getToken();
  // Build a hidden link with auth token in query param is not ideal — use a
  // programmatic fetch + blob download to keep the token in headers.
  apiFetch("/cell-data/export")
    .then((res) => {
      if (!res.ok) throw new Error(`Export failed: ${res.status}`);
      return res.blob();
    })
    .then((blob) => {
      const url = URL.createObjectURL(blob);
      const a   = document.createElement("a");
      a.href     = url;
      a.download = `ant-measurements-${new Date().toISOString().slice(0, 10)}.csv`;
      a.click();
      URL.revokeObjectURL(url);
    })
    .catch((err) => alert(err.message));
});

// ─────────────────────────────────────────────────────────────────────────────
// Auto-refresh
// ─────────────────────────────────────────────────────────────────────────────

let autoRefreshInterval = null;

nodes.autoRefreshToggle.addEventListener("change", () => {
  if (nodes.autoRefreshToggle.checked) {
    autoRefreshInterval = setInterval(init, 30_000);
  } else {
    clearInterval(autoRefreshInterval);
    autoRefreshInterval = null;
  }
});

// ─────────────────────────────────────────────────────────────────────────────
// Event bindings
// ─────────────────────────────────────────────────────────────────────────────

function bindEvents() {
  [nodes.searchInput, nodes.deviceFilter, nodes.modelFilter,
   nodes.networkFilter, nodes.operatorFilter, nodes.sortBy, nodes.sortDir]
    .forEach((el) => el.addEventListener("input", applyView));

  nodes.chartDeviceSelect.addEventListener("change", loadChart);
  nodes.chartHoursSelect.addEventListener("change", loadChart);
  nodes.refreshBtn.addEventListener("click", init);
}

// ─────────────────────────────────────────────────────────────────────────────
// Init / clear
// ─────────────────────────────────────────────────────────────────────────────

function clearDashboard() {
  state.items = [];
  state.stats = null;
  state.filteredItems = [];
  nodes.totalMeasurements.textContent = "—";
  nodes.connectedDevices.textContent  = "—";
  nodes.operatorsCount.textContent    = "—";
  nodes.networkTypesCount.textContent = "—";
  nodes.networkBadges.innerHTML       = "";
  nodes.operatorBadges.innerHTML      = "";
  nodes.measurementsBody.innerHTML    = "";
  const dg = $("devicesGrid"); if (dg) dg.innerHTML = "";
  $("deviceDetail").hidden = true;
  if (signalChart) { signalChart.data.datasets = []; signalChart.update(); }
  if (deviceDetailChart) { deviceDetailChart.destroy(); deviceDetailChart = null; }
}

async function init() {
  try {
    nodes.refreshBtn.disabled = true;
    nodes.refreshBtn.textContent = "Loading…";
    await fetchData();
    renderStats();
    populateFilters();
    populateChartDeviceSelect();
    renderDevicesGrid();
    applyView();
    await loadChart();
  } catch (err) {
    if (!loginOverlay || loginOverlay.hidden) {
      nodes.measurementsBody.innerHTML =
        `<tr><td colspan="9" class="empty">${escapeHtml(err.message || "Failed to load dashboard data")}</td></tr>`;
    }
  } finally {
    nodes.refreshBtn.disabled = false;
    nodes.refreshBtn.textContent = "Refresh";
  }
}

// ─────────────────────────────────────────────────────────────────────────────
// Per-device stats grid + detail panel
// ─────────────────────────────────────────────────────────────────────────────

let deviceDetailChart = null;
let activeDeviceId = null;

function renderDevicesGrid() {
  const devicesGrid = $("devicesGrid");
  const perDevice = state.stats?.per_device || [];

  if (!perDevice.length) {
    devicesGrid.innerHTML = '<p style="color:var(--muted);padding:.5rem">No devices yet.</p>';
    return;
  }

  devicesGrid.innerHTML = perDevice.map((d) => `
    <div class="device-card${activeDeviceId === d.device_id ? " active" : ""}"
         data-device="${escapeHtml(d.device_id)}"
         role="button" tabindex="0">
      <h4>${escapeHtml(d.model || d.device_id)}</h4>
      ${d.model ? `<p class="device-id">${escapeHtml(d.device_id)}</p>` : ""}
      <div style="display:flex;flex-direction:column;gap:.2rem;font-size:.82rem">
        <span>📶 Avg signal: <strong>${d.avg_signal_power_dbm != null ? d.avg_signal_power_dbm.toFixed(1) + " dBm" : "—"}</strong></span>
        <span>📊 Measurements: <strong>${formatNumber(d.measurement_count)}</strong></span>
        ${d.last_seen ? `<span>🕐 Last seen: <strong>${formatDate(d.last_seen)}</strong></span>` : ""}
      </div>
    </div>
  `).join("");

  devicesGrid.querySelectorAll(".device-card").forEach((card) => {
    card.addEventListener("click", () => openDeviceDetail(card.dataset.device));
    card.addEventListener("keydown", (e) => { if (e.key === "Enter" || e.key === " ") openDeviceDetail(card.dataset.device); });
  });
}

async function openDeviceDetail(deviceId) {
  activeDeviceId = deviceId;
  renderDevicesGrid();

  const panel = $("deviceDetail");
  const title = $("deviceDetailTitle");
  const meta  = $("deviceDetailMeta");

  const deviceStats = state.stats?.per_device?.find((d) => d.device_id === deviceId);
  title.textContent = deviceStats?.model || deviceId;

  meta.innerHTML = [
    ["Device ID",      deviceId],
    ["Model",          deviceStats?.model || "—"],
    ["Avg Signal",     deviceStats?.avg_signal_power_dbm != null ? `${deviceStats.avg_signal_power_dbm.toFixed(1)} dBm` : "—"],
    ["Measurements",   formatNumber(deviceStats?.measurement_count)],
    ["Last Seen",      deviceStats?.last_seen ? formatDate(deviceStats.last_seen) : "—"],
  ].map(([label, value]) => `
    <div class="detail-meta-item">
      <span>${escapeHtml(label)}</span>
      <span>${escapeHtml(String(value))}</span>
    </div>
  `).join("");

  panel.hidden = false;
  panel.scrollIntoView({ behavior: "smooth", block: "start" });

  // Sync the chart device selector and load chart
  nodes.chartDeviceSelect.value = deviceId;
  await loadChart();

  // Also load a mini chart in the detail panel
  await loadDeviceDetailChart(deviceId);
}

async function loadDeviceDetailChart(deviceId) {
  const hours = 24;
  try {
    const res = await apiFetch(`/cell-data/timeseries?device_id=${encodeURIComponent(deviceId)}&hours=${hours}`);
    if (!res.ok) return;
    const data = await res.json();
    const points = data.points || [];

    const ctx = document.getElementById("deviceDetailChart").getContext("2d");
    if (deviceDetailChart) deviceDetailChart.destroy();

    deviceDetailChart = new Chart(ctx, {
      type: "line",
      data: {
        datasets: [{
          label: "Signal Power (dBm)",
          data: points.map((p) => ({ x: new Date(p.timestamp), y: p.signal_power_dbm })),
          borderColor: "#7c9cff",
          backgroundColor: "rgba(124,156,255,0.1)",
          fill: true,
          tension: 0.3,
          pointRadius: 0,
        }],
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: { legend: { display: false } },
        scales: {
          x: {
            type: "time",
            ticks: { color: "#9ea7c2", maxTicksLimit: 6 },
            grid: { color: "rgba(255,255,255,0.06)" },
          },
          y: {
            ticks: { color: "#9ea7c2", callback: (v) => `${v} dBm` },
            grid: { color: "rgba(255,255,255,0.06)" },
          },
        },
      },
    });
  } catch (_) { /* silently skip if chart fails */ }
}

$("deviceDetailClose").addEventListener("click", () => {
  $("deviceDetail").hidden = true;
  activeDeviceId = null;
  renderDevicesGrid();
  if (deviceDetailChart) { deviceDetailChart.destroy(); deviceDetailChart = null; }
});

// ─────────────────────────────────────────────────────────────────────────────
// Bootstrap
// ─────────────────────────────────────────────────────────────────────────────

bindEvents();
initChart();

if (getToken()) {
  init();
} else {
  showLogin();
}
