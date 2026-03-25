const state = {
  items: [],
  stats: null,
  filteredItems: [],
};

const $ = (id) => document.getElementById(id);

const nodes = {
  refreshBtn: $("refreshBtn"),
  totalMeasurements: $("totalMeasurements"),
  connectedDevices: $("connectedDevices"),
  operatorsCount: $("operatorsCount"),
  networkTypesCount: $("networkTypesCount"),
  operatorBadges: $("operatorBadges"),
  networkBadges: $("networkBadges"),
  measurementsBody: $("measurementsBody"),
  resultsMeta: $("resultsMeta"),
  searchInput: $("searchInput"),
  deviceFilter: $("deviceFilter"),
  modelFilter: $("modelFilter"),
  networkFilter: $("networkFilter"),
  operatorFilter: $("operatorFilter"),
  sortBy: $("sortBy"),
  sortDir: $("sortDir"),
};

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

async function fetchData() {
  const [statsRes, itemsRes] = await Promise.all([
    fetch("/stats/"),
    fetch("/cell-data/?limit=5000"),
  ]);

  if (!statsRes.ok) {
    throw new Error(`Failed loading stats: ${statsRes.status}`);
  }
  if (!itemsRes.ok) {
    throw new Error(`Failed loading measurements: ${itemsRes.status}`);
  }

  state.stats = await statsRes.json();
  const itemsPayload = await itemsRes.json();
  state.items = itemsPayload.items || [];
}

function renderStats() {
  const stats = state.stats;
  if (!stats) return;

  nodes.totalMeasurements.textContent = formatNumber(stats.total_measurements);
  nodes.connectedDevices.textContent = formatNumber(stats.connected_devices);
  nodes.operatorsCount.textContent = formatNumber(stats.per_operator?.length ?? 0);
  nodes.networkTypesCount.textContent = formatNumber(stats.per_network_type?.length ?? 0);

  const networkBadges = (stats.per_network_type || [])
    .sort((a, b) => b.measurement_count - a.measurement_count)
    .map((it) => `<span class="badge">${it.network_type}: ${formatNumber(it.measurement_count)}</span>`)
    .join("");

  const operatorBadges = (stats.per_operator || [])
    .sort((a, b) => b.measurement_count - a.measurement_count)
    .map((it) => `<span class="badge">${it.operator_name}: ${formatNumber(it.measurement_count)}</span>`)
    .join("");

  nodes.networkBadges.innerHTML = networkBadges || '<span class="badge">No data</span>';
  nodes.operatorBadges.innerHTML = operatorBadges || '<span class="badge">No data</span>';
}

function uniqueValues(items, key) {
  return [...new Set(items.map((it) => it[key]).filter(Boolean))].sort((a, b) => String(a).localeCompare(String(b)));
}

function populateFilters() {
  const fill = (select, values) => {
    select.innerHTML = '<option value="">All</option>' + values.map((v) => `<option value="${escapeHtml(String(v))}">${escapeHtml(String(v))}</option>`).join("");
  };
  fill(nodes.deviceFilter, uniqueValues(state.items, "device_id"));
  fill(nodes.modelFilter, uniqueValues(state.items, "device_model"));
  fill(nodes.networkFilter, uniqueValues(state.items, "network_type"));
  fill(nodes.operatorFilter, uniqueValues(state.items, "operator_name"));
}

function escapeHtml(raw) {
  return raw
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
}

function applyView() {
  const search = nodes.searchInput.value.trim().toLowerCase();
  const deviceId = nodes.deviceFilter.value;
  const model = nodes.modelFilter.value;
  const network = nodes.networkFilter.value;
  const operator = nodes.operatorFilter.value;
  const sortBy = nodes.sortBy.value;
  const sortDir = nodes.sortDir.value;

  let filtered = state.items.filter((item) => {
    if (deviceId && (item.device_id || "") !== deviceId) return false;
    if (model && (item.device_model || "") !== model) return false;
    if (network && (item.network_type || "") !== network) return false;
    if (operator && (item.operator_name || "") !== operator) return false;

    if (!search) return true;
    const searchBlob = [
      item.device_id,
      item.device_model,
      item.operator_name,
      item.mcc_mnc,
      item.network_type,
      item.frequency_band,
      item.cell_id,
      item.signal_power_dbm,
      item.snr_db,
    ]
      .filter((v) => v !== null && v !== undefined)
      .join(" ")
      .toLowerCase();
    return searchBlob.includes(search);
  });

  filtered.sort((a, b) => compareValues(a[sortBy], b[sortBy], sortDir));

  state.filteredItems = filtered;
  renderTable();
}

function compareValues(a, b, dir) {
  const d = dir === "asc" ? 1 : -1;

  if (a === null || a === undefined) return 1;
  if (b === null || b === undefined) return -1;

  const da = Date.parse(a);
  const db = Date.parse(b);
  if (!Number.isNaN(da) && !Number.isNaN(db)) {
    return (da - db) * d;
  }

  if (typeof a === "number" && typeof b === "number") {
    return (a - b) * d;
  }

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

  const rows = items.map((it) => `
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

  nodes.measurementsBody.innerHTML = rows;
}

function bindEvents() {
  [
    nodes.searchInput,
    nodes.deviceFilter,
    nodes.modelFilter,
    nodes.networkFilter,
    nodes.operatorFilter,
    nodes.sortBy,
    nodes.sortDir,
  ].forEach((el) => el.addEventListener("input", applyView));

  nodes.refreshBtn.addEventListener("click", init);
}

async function init() {
  try {
    nodes.refreshBtn.disabled = true;
    nodes.refreshBtn.textContent = "Loading...";
    await fetchData();
    renderStats();
    populateFilters();
    applyView();
  } catch (err) {
    console.error(err);
    nodes.measurementsBody.innerHTML = `<tr><td colspan="9" class="empty">${escapeHtml(err.message || "Failed to load dashboard data")}</td></tr>`;
  } finally {
    nodes.refreshBtn.disabled = false;
    nodes.refreshBtn.textContent = "Refresh";
  }
}

bindEvents();
init();
