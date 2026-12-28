import {installPanes} from "./panes.js";
import {prepareLocal,enqueueLocal,findDuplicates,queueControls} from "./local-transfers.js";
import {inspectFile} from "./quick-preview.js";
import {showBatchRename} from "./batch-rename.js";
import {installDeepSearch} from "./deep-search.js";
import {installOrganizer} from "./organizer.js";
import {installViews} from "./views.js";
const state = {
  sessionId: "",
  remoteLabel: "",
  remoteConnection: null,
  current: { side: "home", path: "", parent: "", title: "ホーム", entries: [] },
  locations: [],
  servers: [],
  sshHosts: [],
  recentPlaces: loadRecentPlaces(),
  recentFiles: [],
  selected: new Set(),
  selectionAnchor: "",
  dragItems: null,
  quickLook: null,
  nav: { back: [], forward: [] },
  paneRequest: 0,
  openingFolder: false,
  clipboard: { items: [], mode: "" },
  transfers: new Map(),
  transferTrayCollapsed: false,
  confirmResolve: null,
  infoCopyText: "",
  textDialogResolve: null,
  theme: localStorage.getItem("filnio.theme") || "system",
  viewMode: localStorage.getItem("filnio.viewMode") || "list",
  foldersFirst: true, groupBy: "none",
  sort: "name",
  sortDir: "asc",
  query: "",
  typeFilter: "all",
  tagFilters: [],
  media: {
    element: null,
    entry: null,
    playlist: [],
    index: -1,
    speed: Number(localStorage.getItem("filnio.mediaSpeed") || "1"),
    repeat: localStorage.getItem("filnio.repeatMode") || (localStorage.getItem("filnio.repeat") === "1" ? "one" : "all"),
    queueOpen: localStorage.getItem("filnio.queueOpen") === "1",
    minimized: false
  }
};

const macKeys = /Mac/.test(navigator.platform);
const copyDrop = event => macKeys ? event.altKey : event.ctrlKey;
const $ = (selector) => document.querySelector(selector);

// --- Theme (system / light / dark) -----------------------------------------

const THEME_LABELS = { system: "システム", light: "ライト", dark: "ダーク" };

function applyTheme() {
  const theme = state.theme;
  if (theme === "light" || theme === "dark") {
    document.documentElement.dataset.theme = theme;
  } else {
    delete document.documentElement.dataset.theme;
  }
}

function cycleTheme() {
  const order = ["system", "light", "dark"];
  state.theme = order[(order.indexOf(state.theme) + 1) % order.length];
  localStorage.setItem("filnio.theme", state.theme);
  applyTheme();
  toast(`テーマ: ${THEME_LABELS[state.theme]}`);
}

// --- Resizable panes (sidebar / preview) ------------------------------------

const appearanceDefaults = {font:14,row:40,tile:144,sidebarW:232,previewW:280};
const appearanceVars = {font:"--file-font",row:"--file-row",tile:"--file-tile",sidebarW:"--sidebar-w",previewW:"--preview-w"};
function applySize(name,value) {
  if (!Object.hasOwn(appearanceVars,name) || !Number.isFinite(value)) return;
  document.documentElement.style.setProperty(appearanceVars[name], value + "px");
  const slider = document.querySelector('#appearancePanel [data-pref="' + name + '"]');
  if (slider) {
    slider.value = value;
    document.querySelector('output[for="' + slider.id + '"]').value = value + " px";
  }
}
function saveSizes(values) {
  return api("/api/appearance",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(values)}).catch(error => toast(error.message,true));
}
async function setupAppearance() {
  for (const [key,value] of Object.entries(appearanceDefaults)) applySize(key,value);
  const restored = await api("/api/appearance").catch(()=>({}));
  for (const [key,value] of Object.entries(restored)) applySize(key,value);
  views.restore(restored);
  for (const slider of document.querySelectorAll("#appearancePanel input")) {
    slider.addEventListener("input",()=>applySize(slider.dataset.pref,Number(slider.value)));
    slider.addEventListener("change",()=>saveSizes({[slider.dataset.pref]:Number(slider.value)}));
  }
  $("#appearanceReset").addEventListener("click",()=>{
    for (const [key,value] of Object.entries(appearanceDefaults)) applySize(key,value);
    void saveSizes(appearanceDefaults);
  });
}

function bindPaneResizer(handle, { min, max, def, cssVar, storeKey, widthFromX }) {
  if (!handle) return;
  const apply = (value) => {
    document.documentElement.style.setProperty(cssVar, `${value}px`);
    localStorage.setItem(storeKey, String(value));
  };
  handle.addEventListener("pointerdown", (event) => {
    event.preventDefault();
    handle.setPointerCapture(event.pointerId);
    const move = (ev) => apply(Math.max(min, Math.min(max, Math.round(widthFromX(ev.clientX)))));
    const up = () => {
      void saveSizes({[storeKey.slice(7)]:Number.parseInt(document.documentElement.style.getPropertyValue(cssVar)) || def});
      handle.removeEventListener("pointermove", move);
      handle.removeEventListener("pointerup", up);
    };
    handle.addEventListener("pointermove", move);
    handle.addEventListener("pointerup", up);
  });
  handle.addEventListener("dblclick", () => {apply(def); void saveSizes({[storeKey.slice(7)]:def});});
}

function setupPaneResizers() {
  const savedSidebar = Number(localStorage.getItem("filnio.sidebarW"));
  const savedPreview = Number(localStorage.getItem("filnio.previewW"));
  if (savedSidebar) document.documentElement.style.setProperty("--sidebar-w", `${savedSidebar}px`);
  if (savedPreview) document.documentElement.style.setProperty("--preview-w", `${savedPreview}px`);
  bindPaneResizer($("#sidebarResizer"), {
    min: 200, max: 400, def: 284, cssVar: "--sidebar-w", storeKey: "filnio.sidebarW",
    widthFromX: (x) => x
  });
  bindPaneResizer($("#previewResizer"), {
    min: 240, max: 480, def: 320, cssVar: "--preview-w", storeKey: "filnio.previewW",
    widthFromX: (x) => window.innerWidth - x
  });
}

function loadRecentPlaces() {
  try {
    const parsed = JSON.parse(localStorage.getItem("filnio.recentPlaces") || "[]");
    return Array.isArray(parsed) ? parsed.filter((item) => item?.path && item?.side).slice(0, 12) : [];
  } catch {
    return [];
  }
}

function saveRecentPlaces() {
  localStorage.setItem("filnio.recentPlaces", JSON.stringify(state.recentPlaces.slice(0, 12)));
}

const nodes = {
  app: $("#app"),
  main: $(".main"),
  sidebar: $("#sidebar"),
  appState: $("#appState"),
  locationList: $("#locationList"),
  serverList: $("#serverList"),
  sshList: $("#sshList"),
  disconnectBtn: $("#disconnectBtn"),
  backBtn: $("#backBtn"),
  navForwardBtn: $("#navForwardBtn"),
  viewTitle: $("#viewTitle"),
  viewSubtitle: $("#viewSubtitle"),
  pathInput: $("#pathInput"),
  pathbar: $("#pathbar"),
  breadcrumb: $("#breadcrumb"),
  searchInput: $("#searchInput"),
  homeSearchInput: $("#homeSearchInput"),
  browser: $("#browser"),
  workspace: $("#workspace"),
  previewPane: $("#previewPane"),
  homeView: $("#homeView"),
  fileRows: $("#fileRows"),
  listHead: $("#listHead"),
  statusbar: $("#statusbar"),
  connectDialog: $("#connectDialog"),
  connectForm: $("#connectForm"),
  protocolSelect: $("#protocolSelect"),
  portInput: $("#portInput"),
  privateKeyLabel: $("#privateKeyLabel"),
  connectDialogTitle: $("#connectDialogTitle"),
  connectNote: $("#connectNote"),
  rememberCredentialsToggle: $("#rememberCredentialsToggle"),
  contextMenu: $("#contextMenu"),
  infoDialog: $("#infoDialog"),
  infoTitle: $("#infoTitle"),
  infoBody: $("#infoBody"),
  infoCloseBtn: $("#infoCloseBtn"),
  infoCopyPathBtn: $("#infoCopyPathBtn"),
  textDialog: $("#textDialog"),
  textForm: $("#textForm"),
  textTitle: $("#textTitle"),
  textLabel: $("#textLabel"),
  textInput: $("#textInput"),
  textCloseBtn: $("#textCloseBtn"),
  textCancelBtn: $("#textCancelBtn"),
  textSubmitBtn: $("#textSubmitBtn"),
  viewer: $("#viewer"),
  viewerBody: $("#viewerBody"),
  viewerTitle: $("#viewerTitle"),
  viewerSaveBtn: $("#viewerSaveBtn"),
  mediaControls: $("#mediaControls"),
  mediaKind: $("#mediaKind"),
  mediaNowTitle: $("#mediaNowTitle"),
  mediaNowMeta: $("#mediaNowMeta"),
  mediaQueue: $("#mediaQueue"),
  queueToggleBtn: $("#queueToggleBtn"),
  mediaCurrent: $("#mediaCurrent"),
  mediaDuration: $("#mediaDuration"),
  mediaSeek: $("#mediaSeek"),
  playPauseBtn: $("#playPauseBtn"),
  speedSelect: $("#speedSelect"),
  repeatBtn: $("#repeatBtn"),
  miniPlayer: $("#miniPlayer"),
  miniTitle: $("#miniTitle"),
  miniMeta: $("#miniMeta"),
  miniPlayBtn: $("#miniPlayBtn"),
  transferTray: $("#transferTray"),
  transferList: $("#transferList"),
  transferTrayToggle: $("#transferTrayToggle"),
  transferClearBtn: $("#transferClearBtn"),
  dropOverlay: $("#dropOverlay"),
  dropOverlayText: $("#dropOverlayText"),
  settingsDialog: $("#settingsDialog"),
  settingsForm: $("#settingsForm"),
  settingsUrlInput: $("#settingsUrlInput"),
  settingsTokenInput: $("#settingsTokenInput"),
  settingsTokenState: $("#settingsTokenState"),
  settingsMediaState: $("#settingsMediaState"),
  settingsRedlineInput: $("#settingsRedlineInput"),
  settingsFfmpegInput: $("#settingsFfmpegInput"),
  settingsCloseBtn: $("#settingsCloseBtn"),
  settingsCancelBtn: $("#settingsCancelBtn"),
  helpDialog: $("#helpDialog"),
  confirmDialog: $("#confirmDialog"),
  confirmTitle: $("#confirmTitle"),
  confirmMessage: $("#confirmMessage"),
  confirmOkBtn: $("#confirmOkBtn"),
  confirmCancelBtn: $("#confirmCancelBtn"),
  toast: $("#toast")
};

function toast(message, isError = false) {
  if (nodes.connectDialog.open) {
    const status = $("#connectStatus");
    status.hidden = false;
    status.textContent = message;
    status.classList.toggle("error", isError);
    return;
  }
  nodes.toast.textContent = message;
  nodes.toast.classList.toggle("error", isError);
  nodes.toast.classList.add("visible");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => nodes.toast.classList.remove("visible"), 2400);
}

async function api(url, options = {}) {
  const response = await fetch(url, options);
  const contentType = response.headers.get("content-type") || "";
  const payload = contentType.includes("application/json") ? await response.json() : await response.text();
  if (!response.ok) {
    const error = new Error(payload.error || payload || "Request failed.");
    error.challenge = payload.challenge;
    throw error;
  }
  if (["/api/move","/api/rename","/api/delete","/api/local/move-history"].includes(url)) organizer.referencesChanged();
  return payload;
}

function icon(name) {
  const span = document.createElement("span");
  span.className = "material-symbols-outlined";
  span.textContent = name;
  return span;
}

function fileExt(entry) {
  if (!entry?.name || entry.type === "directory") return "";
  return entry.name.includes(".") ? entry.name.split(".").pop().toLowerCase() : "";
}

function isImage(entry) {
  return ["jpg", "jpeg", "png", "gif", "webp", "svg", "bmp"].includes(fileExt(entry));
}

// RAW cine / non-native video: needs server-side decode (REDline / ffmpeg).
const RAW_VIDEO_EXTS = ["r3d"];
const TRANSCODE_VIDEO_EXTS = ["mkv", "avi", "mxf", "mts", "m2ts", "ts", "wmv", "flv", "mpg", "mpeg", "vob", "3gp"];
const NATIVE_VIDEO_EXTS = ["mp4", "m4v", "mov", "webm"];

function isRawVideo(entry) {
  return RAW_VIDEO_EXTS.includes(fileExt(entry));
}

function isVideo(entry) {
  const ext = fileExt(entry);
  return NATIVE_VIDEO_EXTS.includes(ext) || TRANSCODE_VIDEO_EXTS.includes(ext) || RAW_VIDEO_EXTS.includes(ext);
}

// Video the browser can play directly (vs. needing a server proxy).
function isNativeVideo(entry) {
  return NATIVE_VIDEO_EXTS.includes(fileExt(entry));
}

// Server-side thumbnail/decoded preview is only available for local files.
function serverPreviewable(entry) {
  return state.current.side === "local" && (isRawVideo(entry) || (isVideo(entry) && !isNativeVideo(entry)));
}

function isAudio(entry) {
  return ["mp3", "m4a", "aac", "wav", "flac", "ogg"].includes(fileExt(entry));
}

function isText(entry) {
  return ["txt", "md", "json", "js", "ts", "css", "html", "xml", "log", "csv", "yml", "yaml"].includes(fileExt(entry));
}

function entryIcon(entry) {
  if (entry.type === "directory") return "folder";
  if (isImage(entry)) return "image";
  if (isRawVideo(entry)) return "raw_on";
  if (isVideo(entry)) return "play_circle";
  if (isAudio(entry)) return "music_note";
  if (fileExt(entry) === "pdf") return "picture_as_pdf";
  if (["zip", "7z", "rar", "tar", "gz"].includes(fileExt(entry))) return "folder_zip";
  if (isText(entry)) return "article";
  return "draft";
}

function mediaUrl(entry) {
  const path = encodeURIComponent(entry.path);
  if (state.current.side === "remote") {
    return `/api/remote/raw?sessionId=${encodeURIComponent(state.sessionId)}&path=${path}`;
  }
  return `/api/local/raw?path=${path}`;
}

function thumbnailUrl(entry) {
  return `/api/media/thumbnail?path=${encodeURIComponent(entry.path)}`;
}

function proxyUrl(entry) {
  return `/api/media/proxy?path=${encodeURIComponent(entry.path)}`;
}

function formatBytes(value) {
  if (value == null || value === "") return "";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let size = Number(value);
  let unit = 0;
  while (size >= 1024 && unit < units.length - 1) {
    size /= 1024;
    unit += 1;
  }
  return `${size.toFixed(unit ? 1 : 0)} ${units[unit]}`;
}

function formatDate(value) {
  if (!value || !Number.isFinite(Date.parse(value))) return "—";
  return new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" }).format(new Date(value));
}

function kindFor(entry) {
  if (entry.type === "directory") return "フォルダ";
  const ext = fileExt(entry);
  return ext ? `${ext.toUpperCase()} ファイル` : "ファイル";
}

const dateLabels = {modified:"更新日時", added:"追加日", created:"作成日", accessed:"最終アクセス"};

function effectiveSort() {
  const key = state.sort;
  if (dateLabels[key] && key !== "modified" && !state.current.entries.some(e => e[key+"At"])) return "modified";
  return key;
}

function sortEntries(entries) {
  const sort = effectiveSort();
  const dir = state.sortDir === "desc" ? -1 : 1;
  const collator = new Intl.Collator(undefined,{sensitivity:"base",numeric:true});
  const values = new Map();
  for (const e of entries) {
    if (dateLabels[sort]) values.set(e, Date.parse(e[sort+"At"]));
    if (sort === "size") values.set(e, e.type === "directory" ? NaN : e.size);
  }
  return [...entries].sort((a,b) => {
    let cmp = 0;
    if (values.size) {
      const x = values.get(a), y = values.get(b);
      // Missing dates and folders without a size go last in both directions.
      if (Number.isFinite(x) !== Number.isFinite(y)) return Number.isFinite(x) ? -1 : 1;
      cmp = x - y;
    } else {
      if (state.foldersFirst && a.type !== b.type) return a.type === "directory" ? -1 : 1;
      if (sort === "kind") cmp = collator.compare(kindFor(a),kindFor(b));
    }
    return (cmp || collator.compare(a.name,b.name)) * dir;
  });
}

function visibleEntries() {
  const q = state.query.trim().toLowerCase();
  const entries = sortEntries(state.current.entries);
  return views.group(entries.filter((entry) => (!q || entry.name.toLowerCase().includes(q)) && matchesType(entry) && organizer.matches(entry)));
}

function matchesType(entry) {
  if (state.typeFilter === "all") return true;
  if (state.typeFilter === "folders") return entry.type === "directory";
  if (entry.type === "directory") return false;
  if (state.typeFilter === "images") return isImage(entry);
  if (state.typeFilter === "videos") return isVideo(entry) || isRawVideo(entry);
  if (state.typeFilter === "audio") return isAudio(entry);
  if (state.typeFilter === "archives") return /\.(zip|7z|rar|tar|gz|bz2|xz)$/i.test(entry.name);
  return /\.(pdf|txt|md|csv|json|xml|html?|docx?|xlsx?|pptx?|odt|ods|rtf|log)$/i.test(entry.name);
}

function resetSearch() {
  state.query = "";
  state.tagFilters = [];
  state.typeFilter = "all";
  nodes.searchInput.value = nodes.homeSearchInput.value = "";
  $("#typeFilter").value = "all";
  syncFileCommands();
}

function syncFileCommands() {
  $("#searchClearBtn").classList.toggle("hidden", !state.query);
  $("#resetFiltersBtn").classList.toggle("hidden", !state.query && state.typeFilter === "all" && !state.tagFilters.length);
  const select = $("#folderSort");
  for (const option of select.options) {
    const key = option.value.split("-")[0];
    option.disabled = Boolean(dateLabels[key] && key !== "modified" && !state.current.entries.some(e => e[key+"At"]));
  }
  select.value = effectiveSort() + "-" + state.sortDir;
}

function captureView() {
  return {
    query:state.query, type:state.typeFilter, sort:state.sort, dir:state.sortDir,
    tags:[...state.tagFilters],
    mode:state.viewMode, group:state.groupBy, left:nodes.fileRows.scrollLeft, selected:[...state.selected], anchor:state.selectionAnchor,
    top:nodes.fileRows.scrollTop, focus:document.activeElement?.closest(".file-entry")?.dataset.key
  };
}

function restoreView(view) {
  if (!view) return;
  state.query = nodes.searchInput.value = nodes.homeSearchInput.value = view.query;
  state.typeFilter = $("#typeFilter").value = view.type;
  state.tagFilters = view.tags || [];
  state.viewMode = view.mode;
  state.groupBy = view.group || "none";
  state.sort = view.sort;
  state.sortDir = view.dir;
  state.selected = new Set(view.selected);
  state.selectionAnchor = view.anchor;
  renderSortHeader();
}

function positionView(view) {
  nodes.fileRows.scrollTop = view?.top || 0;
  nodes.fileRows.scrollLeft = view?.left || 0;
  if (!view?.focus) return;
  nodes.fileRows.querySelector(`[data-key="${CSS.escape(view.focus)}"]`)?.focus({preventScroll:true});
}

function currentSnapshot() {
  return {
    view: captureView(),
    side: state.current.side,
    path: state.current.path,
    title: state.current.title,
    remoteLabel: state.remoteLabel
  };
}

function pushCurrentHistory() {
  const current = currentSnapshot();
  if (!current.side) return;
  const last = state.nav.back.at(-1);
  if (last && last.side === current.side && last.path === current.path && last.title === current.title) return;
  state.nav.back.push(current);
  if (state.nav.back.length > 80) state.nav.back.shift();
  state.nav.forward = [];
}

let activeTab = 0;
const tabs = [{location:state.current,nav:state.nav}];
function rememberTab() {
  tabs[activeTab] = {location:state.current,nav:state.nav,session:state.sessionId,view:captureView()};
}
function renderTabs() {
  rememberTab();
  const strip = $("#folderTabs");
  strip.hidden = tabs.length < 2;
  nodes.main.classList.toggle("has-tabs",!strip.hidden);
  strip.replaceChildren(...tabs.map((tab,index)=>{
    const button = document.createElement("button");
    button.type="button"; button.setAttribute("role","tab");
    button.setAttribute("aria-selected",String(index===activeTab));
    button.textContent=tab.location.title;
    button.title=tab.location.path || tab.location.title;
    button.onclick=()=>switchTab(index);
    button.tabIndex=index===activeTab ? 0 : -1;
    button.onauxclick=event=>{if(event.button===1){event.preventDefault();closeTabAt(index);}};
    button.onkeydown=event=>{
      if(!["ArrowRight","ArrowLeft","Home","End"].includes(event.key))return;
      event.preventDefault();
      const target=event.key==="Home"?0:event.key==="End"?tabs.length-1:
        (index+(event.key==="ArrowRight"?1:-1)+tabs.length)%tabs.length;
      switchTab(target);
      strip.querySelector('[aria-selected="true"]')?.focus();
    };
    return button;
  }));
  const add=document.createElement("button");
  add.type="button"; add.textContent="+"; add.title="新しいタブ"; add.setAttribute("aria-label",add.title); add.onclick=newFolderTab;
  const close=document.createElement("button");
  close.type="button"; close.textContent="×"; close.setAttribute("aria-label","現在のタブを閉じる"); close.onclick=closeFolderTab;
  close.title="現在のタブを閉じる";
  strip.append(add,close);
  if(!strip.hidden) strip.querySelector('[aria-selected="true"]')?.scrollIntoView({inline:"nearest",block:"nearest"});
}
function switchTab(index) {
  if (activeTab===index || !tabs[index]) return;
  rememberTab(); activateTab(index);
}
function activateTab(index) {
  const tab=tabs[index]; activeTab=index;
  state.paneRequest++; state.openingFolder=false;
  clearSelection(false); resetSearch(); state.selectionAnchor="";
  state.nav=tab.nav;
  if (tab.session!==state.sessionId) {
    for(const key of ["back","forward"]) state.nav[key]=state.nav[key].filter(s=>s.side!=="remote");
    if(tab.location.side==="remote") {setHome({skipHistory:true}); return;}
  }
  state.current=tab.location;
  if(state.current.side==="home") {setHome({skipHistory:true});return;}
  restoreView(tab.view);
  updateChrome(); renderRows();
  positionView(tab.view);
}
function newFolderTab() {
  rememberTab();
  tabs.push({location:{...state.current,entries:[...state.current.entries]},nav:{back:[],forward:[]},session:state.sessionId});
  activateTab(tabs.length-1);
}
function closeFolderTab() {
  if (tabs.length===1) { if (panes.active()) panes.toggleSplit(); else window.close(); return; }
  tabs.splice(activeTab,1); activateTab(Math.min(activeTab,tabs.length-1));
}
function closeTabAt(index) {
  if (index === activeTab) return closeFolderTab();
  tabs.splice(index, 1);
  if (index < activeTab) activeTab--;
  renderTabs();
}
function openFolderTab(entry) {
  if (entry.type !== "directory") return;
  const side = state.current.side;
  newFolderTab();
  return loadPane(entry.path, {side, title:entry.name, skipHistory:true});
}
function updateNavButtons() {
  renderTabs();
  nodes.backBtn.disabled = !state.nav.back.length;
  nodes.navForwardBtn.disabled = !state.nav.forward.length;
}

async function navigateSnapshot(snapshot, stack = "back") {
  if (!snapshot) return;
  state.nav[stack === "back" ? "forward" : "back"].push(currentSnapshot());
  if (snapshot.side === "home") {
    setHome({ skipHistory: true });
    return;
  }
  await loadPane(snapshot.path, {
    side: snapshot.side,
    title: snapshot.title,
    view: snapshot.view,
    skipHistory: true
  });
}

function setHome(options = {}) {
  state.paneRequest++;
  state.openingFolder = false;
  resetSearch();
  if (!options.skipHistory && state.current.side !== "home") pushCurrentHistory();
  clearSelection(false);
  state.current = { side: "home", path: "", parent: "", title: "ホーム", entries: [] };
  nodes.homeView.classList.remove("hidden");
  nodes.workspace.classList.add("hidden");
  nodes.pathbar.classList.add("hidden");
  nodes.main.classList.add("home-mode");
  nodes.viewTitle.textContent = "ホーム";
  nodes.viewSubtitle.textContent = "";
  nodes.pathInput.value = "";
  nodes.breadcrumb.textContent = "";
  updateChrome();
  renderHome();
}

function setSidebar(open) {
  nodes.app.dataset.sidebar = open ? "open" : "closed";
  nodes.app.classList.toggle("sidebar-open", open);
  nodes.app.classList.toggle("sidebar-collapsed", !open);
  nodes.sidebar.setAttribute("aria-hidden", String(!open));
  nodes.sidebar.inert = !open;
  const toggle = $("#sidebarToggle");
  const icon = toggle?.querySelector(".material-symbols-outlined");
  if (toggle) {
    toggle.setAttribute("aria-expanded", String(open));
    toggle.title = open ? "サイドバーを閉じる" : "サイドバーを開く";
  }
  if (icon) icon.textContent = open ? "left_panel_close" : "menu";
}

function closeSidebarOnNarrow() {
  if (panes.active() || window.matchMedia("(max-width: 1180px)").matches) setSidebar(false);
}

function updateChrome() {
  panes.update();
  updateDeepSearch();
  const isHome = state.current.side === "home";
  window.filnioFavorites.update(state.current.side, state.current.path);
  if (isHome) organizer.syncFilters();
  nodes.homeView.classList.toggle("hidden", !isHome);
  nodes.workspace.classList.toggle("hidden", isHome);
  nodes.pathbar.classList.toggle("hidden", isHome);
  nodes.main.classList.toggle("home-mode", isHome);
  nodes.viewTitle.textContent = state.current.title;
  nodes.viewSubtitle.textContent = state.current.path;
  nodes.pathInput.value = state.current.path;
  renderBreadcrumb();
  nodes.disconnectBtn.disabled = !state.sessionId;
  nodes.fileRows.className = `file-list ${state.viewMode}`;
  views.layout();
  nodes.browser.classList.toggle("grid-mode", state.viewMode === "grid");
  nodes.browser.classList.toggle("list-mode", state.viewMode === "list");
  nodes.listHead.classList.toggle("hidden", state.viewMode !== "list");
  $("#viewToggleBtn span").textContent = state.viewMode === "grid" ? "view_list" : "grid_view";
  nodes.locationList.querySelectorAll(".side-item").forEach((button) => {
    button.classList.toggle("active", button.dataset.side === state.current.side && button.dataset.path === state.current.path);
  });
  renderConnectionState();
  updateNavButtons();
  renderPreviewPane();
}

function localBreadcrumbItems(pathValue) {
  if (pathValue?.startsWith("/")) return remoteBreadcrumbItems(pathValue, "/");
  const normalized = String(pathValue || "").replace(/\//g, "\\");
  const drive = normalized.match(/^[A-Za-z]:\\/);
  const root = drive ? drive[0] : "";
  const rest = root ? normalized.slice(root.length) : normalized;
  const parts = rest.split("\\").filter(Boolean);
  const items = [];
  let current = root || "";
  if (root) items.push({ label: root, path: root });
  for (const part of parts) {
    current = current ? `${current.replace(/\\?$/, "\\")}${part}` : part;
    items.push({ label: part, path: current });
  }
  return items.length ? items : [{ label: pathValue || "Files", path: pathValue || "" }];
}

function remoteBreadcrumbItems(pathValue, label = state.remoteLabel || "Remote") {
  const clean = String(pathValue || "/").replace(/\/+/g, "/");
  const parts = clean.split("/").filter(Boolean);
  const rootLabel = label;
  const items = [{ label: rootLabel, path: "/" }];
  let current = "";
  for (const part of parts) {
    current += `/${part}`;
    items.push({ label: part, path: current });
  }
  return items;
}

function renderBreadcrumb() {
  const items = state.current.side === "remote"
    ? remoteBreadcrumbItems(state.current.path)
    : localBreadcrumbItems(state.current.path);
  nodes.breadcrumb.replaceChildren(...items.map((item, index) => {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "crumb";
    button.title = item.path;
    button.dataset.path = item.path;
    button.textContent = item.label;
    button.disabled = index === items.length - 1;
    button.addEventListener("click", () => loadPane(item.path, {
      side: state.current.side,
      title: titleFromPath(item.path)
    }));
    if (index < items.length - 1) {
      const separator = document.createElement("span");
      separator.className = "crumb-separator material-symbols-outlined";
      separator.textContent = "chevron_right";
      const wrapper = document.createDocumentFragment();
      wrapper.append(button, separator);
      return wrapper;
    }
    return button;
  }));
  if (panes.active()) nodes.breadcrumb.scrollLeft = nodes.breadcrumb.scrollWidth;
}

function recentIcon(place) {
  if (place.side === "remote") return "cloud_sync";
  const matched = state.locations.find((location) => location.path === place.path);
  return matched?.icon || "folder";
}

function recordRecentPlace(place) {
  if (!place?.path || place.side === "home") return;
  const normalized = {
    side: place.side,
    path: place.path,
    title: place.title || titleFromPath(place.path),
    label: place.label || place.title || titleFromPath(place.path),
    remoteLabel: place.remoteLabel || "",
    serverId: place.serverId || "",
    configHost: place.configHost || "",
    updatedAt: Date.now()
  };
  state.recentPlaces = [
    normalized,
    ...state.recentPlaces.filter((item) => !(item.side === normalized.side && item.path === normalized.path && (item.remoteLabel || "") === normalized.remoteLabel))
  ].slice(0, 12);
  saveRecentPlaces();
  void api("/api/recent-places", {method:"POST", headers:{"Content-Type":"application/json"},
    body:JSON.stringify(normalized)}).catch(error => toast(error.message, true));
}

async function openRecentPlace(place) {
  if (place.side === "local") {
    await loadPane(place.path, { side: "local", title: state.locations.find(location => location.path === place.path)?.label || titleFromPath(place.path) });
    return;
  }
  if (place.side !== "remote") return;
  const connection = state.remoteConnection;
  const sameEndpoint = (place.serverId && place.serverId === connection?.serverId) ||
    (place.configHost && place.configHost === connection?.configHost);
  if (state.sessionId && sameEndpoint) {
    await loadPane(place.path, { side: "remote", title: place.title || titleFromPath(place.path) });
    return;
  }
  if (place.serverId || place.configHost) {
    await connectWithBody({
      serverId: place.serverId || undefined,
      configHost: place.configHost || undefined,
      initialPath: place.path
    }, place.remoteLabel || place.title);
    return;
  }
  toast("このリモートを先に接続してください", true);
}

const glyphExtensions = {
  archive: "zip zipx 7z rar tar gz gzip bz2 xz zst tgz tbz tbz2 txz tzst cab cpio",
  pdf: "pdf", sheet: "xls xlsx xlsm ods csv tsv", slides: "ppt pptx odp key",
  document: "doc docx odt rtf pages", text: "txt md log srt vtt",
  code: "js jsx tsx mjs cjs py rb rs go java kt cpp h html css json xml yaml yml sh ps1",
  image: "jpg jpeg png gif webp svg bmp heic avif tif tiff nef cr2 dng exr psd",
  model: "blend glb gltf fbx obj stl usd usdz", project: "prproj aep drp fcpxml"
};
const glyphByExtension = new Map(Object.entries(glyphExtensions).flatMap(([kind, list]) =>
  list.split(" ").map(extension => [extension, kind])));
function fileGlyph(entry) {
  if (entry.type === "directory") {
    const folder = document.createElement("span");
    folder.className = "file-glyph folder-glyph";
    folder.setAttribute("aria-hidden", "true");
    return folder;
  }
  const kind = isVideo(entry) ? "video" : isAudio(entry) ? "audio" : glyphByExtension.get(fileExt(entry)) || "file";
  const ns = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(ns, "svg");
  svg.setAttribute("class", "file-glyph format-glyph");
  svg.setAttribute("viewBox","0 0 32 32");
  svg.setAttribute("aria-hidden","true");
  svg.dataset.kind = kind;
  const use = document.createElementNS(ns,"use");
  use.setAttribute("href", "/file-symbols.svg#" + kind);
  svg.append(use);
  return svg;
}

function renderHome() {
  const categoryGrid = $("#categoryGrid");
  const storageGrid = $("#storageGrid");
  const recentStrip = $("#recentStrip");
  const matches = (item) => !state.query || [item.label, item.name, item.path, item.alias, item.host].filter(Boolean).join(" ").toLocaleLowerCase().includes(state.query.toLocaleLowerCase());
  const isStorage = location => /^(drive-|volume-|provider-)/.test(location.id) || location.id === "root" || location.id === "volumes";
  const folders = state.locations.filter(location => !isStorage(location) && !location.network && matches(location));
  const history = state.recentPlaces.filter(place => place?.path && matches(place)).slice(0, 4);
  const recentFolders = history.map(place => {
    const known = place.side === "local" && state.locations.find(location => location.path === place.path);
    return homeCard({
      icon: place.side === "remote" ? "folder_shared" : "folder_open",
      title: known?.label || titleFromPath(place.path),
      detail: place.remoteLabel ? place.remoteLabel + " · " + place.path : place.path,
      action: () => openRecentPlace(place)
    });
  });
  const shortcuts = state.query || !history.length ? folders
    .filter(location => !history.some(place => place.side === "local" && place.path === location.path))
    .map(location => homeCard({icon: location.icon || "folder", title: location.label, action: () => openLocation(location)})) : [];
  $("#placesHeading").textContent = history.length && !state.query ? "最近開いたフォルダ" : "フォルダ";
  categoryGrid.replaceChildren(...recentFolders, ...shortcuts);
  categoryGrid.parentElement.hidden = categoryGrid.childElementCount === 0;
  const drives = state.locations.filter(location => isStorage(location) && matches(location));
  storageGrid.replaceChildren(...drives.map(location => homeCard({icon: location.icon || "hard_drive", title: location.label, detail: location.path === location.label ? "" : location.path, action: () => openLocation(location)})));
  const connections = [
    ...state.locations.filter(location => location.network && matches(location)).map(location => ({icon: "folder_shared", title: location.label, detail: location.path, action: () => openLocation(location)})),
    ...state.servers.filter(matches).map(server => ({icon: "dns", title: server.name || server.host, detail: (server.protocol || "sftp").toUpperCase() + " · " + server.host, action: () => connectToSavedServer(server)})),
    ...state.sshHosts.filter(matches).map(host => ({icon: "terminal", title: host.alias, detail: "SFTP · " + host.host, action: () => connectToSshHost(host)}))
  ];
  const grid = $("#connectionGrid");
  grid.replaceChildren(...connections.map(homeCard));
  if (!connections.length) grid.append(homeEmpty(state.query ? "一致する接続先がありません" : "保存した接続先はありません"));
  const recents = state.recentFiles.filter(matches).slice(0, 12);
  recentStrip.replaceChildren(...recents.map(file => {
    const card = document.createElement("button");
    card.className = "recent-card";
    const thumb = document.createElement("span");
    thumb.className = "recent-thumb";
    thumb.append(fileGlyph(file));
    if (isImage(file) && file.size < 20 * 1024 * 1024) {
      const img = document.createElement("img");
      img.loading = "lazy";
      img.decoding = "async";
      img.alt = "";
      img.addEventListener("error", () => img.remove());
      setLazyMediaSource(img, `/api/local/raw?path=${encodeURIComponent(file.path)}`);
      thumb.append(img);
    }
    card.append(thumb);
    const strong = document.createElement("strong");
    strong.textContent = file.name;
    const detail = document.createElement("small");
    detail.textContent = formatBytes(file.size);
    card.append(strong, detail);
    card.title = file.path;
    card.addEventListener("click", async () => {
      state.query = "";
      nodes.searchInput.value = nodes.homeSearchInput.value = "";
      await loadPane(file.parent, { side: "local" });
      const entry = state.current.entries.find(item => item.path === file.path);
      if (entry) openEntry(entry);
    });
    return card;
  }));
  if (!recents.length) recentStrip.append(homeEmpty(state.query ? "一致するファイルがありません" : "最近のファイルはありません"));
}

function homeEmpty(message) {
  const label = document.createElement("p");
  label.className = "home-empty";
  label.textContent = message;
  return label;
}

function homeCard(item) {
  const button = document.createElement("button");
  button.className = "home-card";
  button.append(icon(item.icon));
  const text = document.createElement("span");
  text.innerHTML = `<strong></strong><small></small>`;
  text.querySelector("strong").textContent = item.title;
  text.querySelector("small").textContent = item.detail || "";
  button.append(text);
  button.addEventListener("click", () => {
    if (item.action) return item.action();
    const location = state.locations.find((loc) => loc.id === item.location);
    if (location) openLocation(location);
  });
  return button;
}

function renderRows() {
  organizer.syncFilters();
  renderSortHeader();
  syncFileCommands();
  const entries = visibleEntries();
  nodes.fileRows.replaceChildren();
  if (!entries.length) {
    nodes.fileRows.classList.add("empty");
    const empty = document.createElement("div");
    empty.className = "empty-state";
    const filtered = Boolean(state.query || state.typeFilter !== "all" || state.tagFilters.length);
    empty.append(icon(filtered ? "search_off" : "folder_open"));
    const title = document.createElement("strong");
    title.textContent = filtered ? "一致する項目がありません" : "空のフォルダ";
    empty.append(title);
    if (filtered) {
      const clear = document.createElement("button");
      clear.textContent = "すべて表示";
      clear.addEventListener("click", () => { resetSearch(); renderRows(); });
      empty.append(clear);
    }
    nodes.fileRows.replaceChildren(empty);
    syncSelectionState();
    updateSelectionStatus();
    renderPreviewPane();
    return;
  }
  nodes.fileRows.classList.remove("empty");
  views.populate(entries,renderEntry);
  syncSelectionState();
  updateSelectionStatus();
  renderPreviewPane();
  requestAnimationFrame(loadVisibleMedia);
  setTimeout(loadVisibleMedia, 120);
}

function entryKey(entry) {
  return `${entry.type}:${entry.path}`;
}

function selectedEntries() {
  return visibleEntries().filter((entry) => state.selected.has(entryKey(entry)));
}

function syncSelectionState() {
  const visibleKeys = new Set(visibleEntries().map(entryKey));
  for (const key of [...state.selected]) {
    if (!visibleKeys.has(key)) state.selected.delete(key);
  }
  if (!visibleKeys.has(state.selectionAnchor)) state.selectionAnchor = "";
  nodes.fileRows.dataset.selection = state.selected.size > 1 ? "multiple" : state.selected.size ? "single" : "none";
  nodes.fileRows.querySelectorAll(".file-entry").forEach((button) => {
    const selected = state.selected.has(button.dataset.key);
    button.classList.toggle("selected", selected);
    button.setAttribute("aria-pressed", String(selected));
  });
}

function fileSizeTotal(entries) {
  const files = entries.filter(entry => entry.type !== "directory");
  if (!files.length) return "";
  const size = formatBytes(files.reduce((sum, file) => sum + (file.size || 0), 0));
  return files.length === entries.length ? size : "ファイルのみ " + size;
}

function updateSelectionStatus() {
  panes.update();
  syncFileCommands();
  const entries = visibleEntries();
  const folders = entries.filter((entry) => entry.type === "directory").length;
  const selected = selectedEntries();
  if (selected.length) {
    const total = fileSizeTotal(selected);
    nodes.statusbar.textContent = `${selected.length}件選択 / ${entries.length}件表示${total ? " · " + total : ""}`;
  } else {
    const total = fileSizeTotal(entries);
    const clip = state.clipboard.items.length ? ` / ${state.clipboard.mode === "move" ? "移動" : "コピー"}待機${state.clipboard.items.length}件` : "";
    nodes.statusbar.textContent = `${entries.length} / ${state.current.entries.length}件表示 · フォルダ${folders}件${total ? " · " + total : ""}${clip}`;
  }
}

function toggleSelection(entry, force) {
  const key = entryKey(entry);
  const next = force == null ? !state.selected.has(key) : Boolean(force);
  if (next) state.selected.add(key);
  else state.selected.delete(key);
  syncSelectionState();
  updateSelectionStatus();
  renderPreviewPane();
}

function clearSelection(render = true) {
  state.selected.clear();
  state.selectionAnchor = "";
  if (render) {
    syncSelectionState();
    updateSelectionStatus();
    renderPreviewPane();
  }
}

function selectAllVisible() {
  for (const entry of visibleEntries()) state.selected.add(entryKey(entry));
  syncSelectionState();
  updateSelectionStatus();
  renderPreviewPane();
}

// Type-ahead: typing jumps to the first entry starting with the buffer.
const typeahead = { buffer: "", timer: 0 };

function typeaheadJump(char) {
  clearTimeout(typeahead.timer);
  typeahead.buffer += char.toLowerCase();
  typeahead.timer = setTimeout(() => { typeahead.buffer = ""; }, 900);
  const match = visibleEntries().find((entry) => entry.name.toLowerCase().startsWith(typeahead.buffer));
  if (!match) return;
  clearSelection(false);
  state.selectionAnchor = entryKey(match);
  state.selected.add(entryKey(match));
  syncSelectionState();
  updateSelectionStatus();
  renderPreviewPane();
  const row = nodes.fileRows.querySelector(`[data-key="${CSS.escape(entryKey(match))}"]`);
  row?.focus({preventScroll:true});
  row?.scrollIntoView({ block: "nearest" });
}

// Shift+click: select the contiguous range between the anchor and the target.
// When `replace` is true (plain Shift) the range replaces the selection;
// Ctrl+Shift adds the range to it.
function selectRangeTo(entry, replace) {
  const entries = visibleEntries();
  const anchorIndex = entries.findIndex((item) => entryKey(item) === state.selectionAnchor);
  const targetIndex = entries.findIndex((item) => entryKey(item) === entryKey(entry));
  if (anchorIndex < 0 || targetIndex < 0) {
    state.selectionAnchor = entryKey(entry);
    toggleSelection(entry, true);
    return;
  }
  if (replace) state.selected.clear();
  const [from, to] = anchorIndex <= targetIndex ? [anchorIndex, targetIndex] : [targetIndex, anchorIndex];
  for (let index = from; index <= to; index += 1) state.selected.add(entryKey(entries[index]));
  syncSelectionState();
  updateSelectionStatus();
  renderPreviewPane();
}

function previewEntry() {
  const selected = selectedEntries();
  if (selected.length === 1) return selected[0];
  if (selected.length > 1) return null;
  return visibleEntries()[0] || null;
}

function renderPreviewPane() {
  if (!nodes.previewPane || state.current.side === "home") return;
  const selected = selectedEntries();
  const entry = previewEntry();
  views.preview(entry);
  const sourceLabel = state.current.side === "remote"
    ? state.remoteLabel || "Remote"
    : "この端末";
  nodes.previewPane.replaceChildren();

  const header = document.createElement("div");
  header.className = "preview-head";
  const source = document.createElement("span");
  source.textContent = sourceLabel;
  const title = document.createElement("strong");
  title.textContent = selected.length > 1 ? `${selected.length}件を選択` : entry?.name || "プレビュー";
  header.append(source, title);
  nodes.previewPane.append(header);

  if (state.clipboard.split && state.clipboard.items.length) {
    source.textContent = state.clipboard.mode === "move" ? "移動元" : "コピー元";
    title.textContent = state.clipboard.source;
    for (const file of state.clipboard.items) {
      const row = document.createElement("div");
      row.className = "tray-source-file";
      row.append(icon(entryIcon(file)), document.createTextNode(file.name));
      nodes.previewPane.append(row);
    }
    return;
  }

  if (selected.length > 1) {
    const total = fileSizeTotal(selected);
    const folders = selected.filter((item) => item.type === "directory").length;
    nodes.previewPane.append(previewStat("項目", `${selected.length}件`), previewStat("フォルダ", `${folders}件`), previewStat("サイズ", total || "—"));
    return;
  }

  if (!entry) {
    const empty = document.createElement("div");
    empty.className = "preview-empty";
    empty.append(icon("folder_open"));
    const text = document.createElement("span");
    text.textContent = "項目を選択すると詳細を表示します";
    empty.append(text);
    nodes.previewPane.append(empty);
    return;
  }

  const hero = document.createElement("div");
  hero.className = "preview-hero";
  if (isImage(entry) && !entry.providerManaged && (!entry.cloud || entry.cloud.complete)) {
    const img = document.createElement("img");
    img.loading = "lazy";
    img.decoding = "async";
    img.src = mediaUrl(entry);
    hero.append(img);
  } else {
    hero.append(fileGlyph(entry));
  }
  nodes.previewPane.prepend(hero);

  nodes.previewPane.append(
    previewStat("種類", kindFor(entry)),
    previewStat("サイズ", entry.type === "directory" ? "—" : formatBytes(entry.size)),
    previewStat("更新日時", formatDate(entry.modifiedAt)),
    ...(entry.addedAt ? [previewStat("追加日",formatDate(entry.addedAt))] : []),
    ...(storageDescription(entry) ? [previewStat("保存状態",storageDescription(entry))] : []),
    previewStat("場所", entry.path),
    previewStat("権限", entry.permissions || "-")
  );
}

function previewStat(label, value) {
  const row = document.createElement("div");
  row.className = "preview-stat";
  const key = document.createElement("span");
  key.textContent = label;
  const val = document.createElement("strong");
  val.textContent = value || "-";
  row.append(key, val);
  return row;
}

const lazyMediaObserver = "IntersectionObserver" in window
  ? new IntersectionObserver((items) => {
      for (const item of items) {
        if (!item.isIntersecting) continue;
        const element = item.target;
        if (element.dataset.src) {
          element.src = element.dataset.src;
          delete element.dataset.src;
        }
        lazyMediaObserver.unobserve(element);
      }
    }, { rootMargin: "360px" })
  : null;

function setLazyMediaSource(element, src) {
  if (!src) return;
  if (lazyMediaObserver) {
    element.dataset.src = src;
    lazyMediaObserver.observe(element);
    return;
  }
  element.src = src;
}

function loadVisibleMedia() {
  const viewportHeight = window.innerHeight || document.documentElement.clientHeight;
  const viewportWidth = window.innerWidth || document.documentElement.clientWidth;
  nodes.fileRows.querySelectorAll("[data-src]").forEach((element) => {
    const rect = element.getBoundingClientRect();
    const visible = rect.bottom >= -240 && rect.right >= -240 && rect.top <= viewportHeight + 480 && rect.left <= viewportWidth + 240;
    if (!visible) return;
    element.src = element.dataset.src;
    delete element.dataset.src;
    lazyMediaObserver?.unobserve(element);
  });
}

function currentSideCanPaste() {
  return !state.openingFolder && (state.current.side === "local" || state.current.side === "remote");
}

function splitName(name) {
  const dot = name.lastIndexOf(".");
  if (dot <= 0) return { base: name, ext: "" };
  return { base: name.slice(0, dot), ext: name.slice(dot) };
}

function uniquePasteName(name, reservedNames) {
  if (!reservedNames.has(name)) {
    reservedNames.add(name);
    return name;
  }
  const { base, ext } = splitName(name);
  for (let index = 1; index < 10000; index += 1) {
    const candidate = `${base} copy${index === 1 ? "" : ` ${index}`}${ext}`;
    if (!reservedNames.has(candidate)) {
      reservedNames.add(candidate);
      return candidate;
    }
  }
  throw new Error("貼り付け先の名前を作成できません。");
}

function joinTargetPath(folderPath, name) {
  if (folderPath.startsWith("/")) {
    return `${folderPath === "/" ? "" : folderPath}/${name}`.replace(/\/+/g, "/");
  }
  const sep = folderPath.endsWith("\\") || folderPath.endsWith("/") ? "" : "\\";
  return `${folderPath}${sep}${name}`;
}

function setClipboard(items, mode) {
  if (!items.length || !currentSideCanPaste()) return;
  state.clipboard = {
    mode,
    source: state.current.path,
    sessionId: state.sessionId,
    items: items.map((entry) => ({
      side: state.current.side,
      name: entry.name,
      path: entry.path,
      type: entry.type
    }))
  };
  panes.shareClip();
  clearSelection();
  updateSelectionStatus();
  toast(`${mode === "move" ? "移動" : "コピー"}: ${items.length}件`);
}

function clearClipboard() {
  state.clipboard = { items: [], mode: "" };
  panes.shareClip();
  updateSelectionStatus();
  renderPreviewPane();
  toast("クリップボードをクリアしました");
}

// --- Transfers (local <-> remote) -----------------------------------------

function connectTransferStream() {
  if (typeof EventSource === "undefined") return;
  const source = new EventSource("/api/transfer/stream");
  source.onmessage = (event) => {
    let payload;
    try { payload = JSON.parse(event.data); } catch { return; }
    if (payload.type === "snapshot") {
      state.transfers.clear();
      for (const job of payload.jobs) state.transfers.set(job.id, job);
    } else if (payload.type === "job") {
      applyTransferJob(payload.job);
    }
    renderTransfers();
  };
  // EventSource reconnects automatically on error; nothing to do.
}

function applyTransferJob(job) {
  const prev = state.transfers.get(job.id);
  state.transfers.set(job.id, job);
  if (job.direction==="local" && panes.active()) panes.update();
  const settled = ["completed", "error", "canceled"].includes(job.status);
  if (settled && (!prev || prev.status !== job.status)) onTransferSettled(job);
}

async function onTransferSettled(job) {
  if (job.direction === "local") {
    const msg = job.label + "　" + job.doneCount + "/" + job.fileCount + "件完了";
    toast(msg + (job.error ? "　"+job.error : job.status==="canceled" ? "　中止しました" : ""),Boolean(job.error));
    if (panes.active()) void panes.peerRefresh();
    if (state.current.side==="local" && !state.openingFolder && !document.querySelector("dialog[open],.inline-rename")) {
      const {path,title} = state.current;
      await loadPane(path,{side:"local",title,skipRecent:true,skipHistory:true,view:captureView(),peerRefresh:true});
    }
    return;
  }
  if (panes.active()) void panes.peerRefresh();
  if (job.status === "completed") {
    toast(`${job.label}: ${job.fileCount}件 完了`);
    if (currentSideCanPaste() && (job.move || destinationIsCurrent(job))) {
      await loadPane(state.current.path, { side: state.current.side, title: state.current.title, skipRecent: true });
    }
  } else if (job.status === "error") {
    toast(`${job.label} 失敗: ${job.error || "不明なエラー"}`, true);
    if (currentSideCanPaste() && (job.phase === "cleaning" || (job.doneCount && destinationIsCurrent(job)))) {
      await loadPane(state.current.path, { side: state.current.side, title: state.current.title, skipRecent: true });
    }
  } else if (job.status === "canceled") {
    toast(`${job.label} をキャンセルしました${job.error ? ` (${job.error})` : ""}`, Boolean(job.error));
  }
}

function destinationIsCurrent(job) {
  return job.destinationDir === state.current.path && (job.direction === "upload" ? state.current.side === "remote" : state.current.side === "local");
}

async function startTransfer({ direction, items, destinationDir, label, move = false }) {
  try {
    const payload = await api("/api/transfer", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ direction, sessionId: state.sessionId, items, destinationDir, label, move })
    });
    // The live stream can already have delivered progress or completion.
    if (payload.job && !state.transfers.has(payload.jobId)) applyTransferJob(payload.job);
    renderTransfers();
    if (!["completed", "error", "canceled"].includes(state.transfers.get(payload.jobId)?.status)) {
      toast(`${label} を開始しました`);
    }
    return true;
  } catch (error) {
    toast(error.message, true);
    return false;
  }
}

async function cancelTransfer(jobId) {
  try {
    await api("/api/transfer/cancel", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ jobId })
    });
  } catch (error) {
    toast(error.message, true);
  }
}

function clearFinishedTransfers() {
  for (const [id, job] of state.transfers) {
    if (["completed", "error", "canceled"].includes(job.status)) state.transfers.delete(id);
  }
  renderTransfers();
}

function transferStatusText(job) {
  if (job.status === "queued") return "待機中";
  if (job.status === "running" && job.phase === "verifying") return "内容を照合中";
  if (job.status === "running" && job.phase === "cleaning") return "移動を確定中";
  if (job.status === "running") return `${job.percent}%`;
  if (job.status === "completed") return "完了";
  if (job.status === "error") return "失敗";
  if (job.status === "canceled") return "キャンセル";
  return job.status;
}

let transferHideTimer;
function renderTransfers() {
  const position = job=>job.status==="running" ? -1 : job.status==="queued" ? job.queueIndex : Infinity;
  const jobs = [...state.transfers.values()].sort((a,b)=>position(a)-position(b) || b.createdAt.localeCompare(a.createdAt));
  clearTimeout(transferHideTimer);
  if (!jobs.length) {
    nodes.transferTray.classList.add("hidden");
    return;
  }
  const active = jobs.filter((job) => job.status === "queued" || job.status === "running").length;
  nodes.transferTray.classList.remove("hidden");
  nodes.transferTray.classList.toggle("collapsed", state.transferTrayCollapsed);
  $("#transferTrayTitle").textContent = active ? `転送 (${active})` : "転送";
  nodes.transferList.replaceChildren(...jobs.map(renderTransferItem));
  if (jobs.every(job=>job.status==="completed" && job.direction==="local")) {
    transferHideTimer = setTimeout(()=>nodes.transferTray.classList.add("hidden"),3500);
  }
}

function renderTransferItem(job) {
  const item = document.createElement("div");
  item.className = `transfer-item ${job.status === "completed" ? "done" : job.status}`;

  const top = document.createElement("div");
  top.className = "transfer-item-top";
  top.append(icon(job.direction==="local" ? (job.move ? "drive_file_move":"content_copy") : job.direction === "upload" ? "upload" : "download"));
  const name = document.createElement("span");
  name.className = "transfer-item-name";
  name.textContent = job.currentName || job.label;
  name.title = job.destinationDir || "";
  top.append(name);
  queueControls(top,job,state.transfers,api,toast);
  if (job.status === "queued" || (job.status === "running" && job.phase !== "cleaning")) {
    const cancel = document.createElement("button");
    cancel.type = "button";
    cancel.className = "transfer-item-cancel";
    cancel.title = job.direction==="local" && job.status==="running" ? "現在の項目が完了したら停止" : "キャンセル";
    cancel.setAttribute("aria-label",cancel.title);
    cancel.append(icon("close"));
    cancel.addEventListener("click", () => cancelTransfer(job.id));
    top.append(cancel);
  }
  item.append(top);

  const bar = document.createElement("div");
  bar.className = "transfer-bar";
  const fill = document.createElement("div");
  fill.className = "transfer-bar-fill";
  fill.style.width = `${job.status === "completed" ? 100 : job.percent}%`;
  bar.append(fill);
  item.append(bar);

  const meta = document.createElement("div");
  meta.className = "transfer-item-meta";
  const detail = document.createElement("span");
  detail.className = "transfer-item-detail";
  const counts = job.fileCount ? `${job.doneCount}/${job.fileCount}` : "";
  detail.textContent = job.error
    ? job.error
    : `${counts}${job.totalBytes ? `  ${formatBytes(job.transferredBytes)} / ${formatBytes(job.totalBytes)}` : ""}`;
  const status = document.createElement("span");
  status.textContent = transferStatusText(job);
  detail.title = detail.textContent;
  meta.append(detail, status);
  item.append(meta);
  return item;
}

async function pasteAcrossSides(clipSide) {
  if (!state.sessionId) {
    toast("先にサーバーへ接続してください", true);
    return;
  }
  const direction = clipSide === "local" && state.current.side === "remote" ? "upload"
    : clipSide === "remote" && state.current.side === "local" ? "download"
      : null;
  if (!direction) {
    toast("この組み合わせでは転送できません", true);
    return;
  }
  const items = state.clipboard.items.map((item) => ({ path: item.path, type: item.type, name: item.name }));
  const tray = state.clipboard;
  const move = tray.mode === "move";
  const label = `${move ? "移動" : direction === "upload" ? "アップロード" : "ダウンロード"} (${items.length})`;
  if (!(await startTransfer({ direction, items, destinationDir: state.current.path, label, move }))) return;
  if (state.clipboard === tray) clearClipboard();
  clearSelection(false);
  updateSelectionStatus();
}

// Explorer -> app drag & drop (Electron exposes OS file paths on dropped files).
function osFilesDragged(event) {
  return Array.from(event.dataTransfer?.types || []).includes("Files");
}

function focusFileByKey(key, extend) {
  const rows = [...nodes.fileRows.querySelectorAll(".file-entry")];
  if (!rows.length) return;
  let from = rows.indexOf(document.activeElement.closest(".file-entry"));
  if (from < 0) from = rows.findIndex(r => state.selected.has(r.dataset.key));
  if (extend && !state.selectionAnchor && from >= 0) state.selectionAnchor = rows[from].dataset.key;
  const columns = state.viewMode === "grid" ? Math.max(1, rows.filter(r=>r.offsetTop===rows[0].offsetTop).length) : 1;
  const page = columns * Math.max(1,Math.floor(nodes.fileRows.clientHeight / Math.max(rows[0].offsetHeight,1)) - 1);
  const step = {arrowup:-columns, arrowdown:columns, arrowleft:-1, arrowright:1, pageup:-page, pagedown:page}[key];
  const index = key==="home" ? 0 : key==="end" ? rows.length-1 : Math.min(rows.length-1, Math.max(0,from+step));
  const row = rows[index], entry = state.current.entries.find(item=>entryKey(item)===row.dataset.key);
  if (!entry) return;
  row.focus({preventScroll:true}); row.scrollIntoView({block:"nearest"});
  if (extend) selectRangeTo(entry,true);
  else row.click();
}

function setupFileGestures() {
  let delta = 0, consumed = false, last = 0, pinch = 0, saveTimer;
  nodes.fileRows.addEventListener("wheel", event => {
    if (document.querySelector("dialog[open]") || !nodes.viewer.classList.contains("hidden")) return;
    const now = performance.now();
    if (now - last > 250) { delta = 0; pinch = 0; consumed = false; }
    last = now;
    const unit = event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? nodes.fileRows.clientHeight : 1;
    if (event.ctrlKey) {
      event.preventDefault();
      delta = 0;
      pinch -= event.deltaY * unit;
      const steps = Math.trunc(pinch / 8);
      if (!steps) return;
      pinch -= steps * 8;
      const slider = $(state.viewMode==="grid" ? "#appearanceTile" : "#appearanceRow");
      const value = Math.max(+slider.min,Math.min(+slider.max,+slider.value + steps * Number(slider.step)));
      applySize(slider.dataset.pref,value);
      clearTimeout(saveTimer); saveTimer=setTimeout(()=>saveSizes({row:+$("#appearanceRow").value,tile:+$("#appearanceTile").value}),250);
      return;
    }
    pinch = 0;
    if (nodes.fileRows.scrollWidth > nodes.fileRows.clientWidth + 2 || Math.abs(event.deltaX) < 2*Math.abs(event.deltaY) || !event.deltaX) {
      delta = 0;
      return;
    }
    event.preventDefault();
    delta += event.deltaX * unit;
    if (!consumed && Math.abs(delta)>=75) {
      consumed=true; (delta<0 ? nodes.backBtn : nodes.navForwardBtn).click();
    }
  },{passive:false});
  window.addEventListener("auxclick",event=>{
    if (![3,4].includes(event.button) || document.querySelector("dialog[open]") || !nodes.viewer.classList.contains("hidden")) return;
    event.preventDefault(); (event.button===3 ? nodes.backBtn : nodes.navForwardBtn).click();
  });
}

function externalDropTarget(element) {
  if (!element || document.querySelector("dialog[open]") || !nodes.viewer.classList.contains("hidden")) return null;
  const place = element.closest('[data-side="local"][data-path]');
  if (place) return {element:place, path:place.dataset.path, side:"local", label:place.querySelector("strong")?.textContent || place.dataset.path};
  if (state.current.side === "home" || !nodes.fileRows.contains(element)) return null;
  const row = element.closest(".file-entry.directory");
  return {element:row || nodes.fileRows, path:row?.dataset.path || state.current.path,
    side:state.current.side, label:row?.title || state.current.title};
}
function setupDragAndDrop() {
  let target;
  const clear = () => {
    target?.classList.remove("drop-target");
    target = null;
    nodes.dropOverlay.classList.add("hidden");
  };
  // The heading pins folders. Existing local shortcuts are copy targets.
  const favorites = $("#favoriteList");
  const copyTarget = event => event.target.closest(".favorite-open[data-favorite]")?.dataset.favorite;
  const folders = () => state.dragItems?.filter(item => item.side === "local" && item.type === "directory") || [];
  const dropOver = event => {
    if (event.defaultPrevented) return;
    event.preventDefault();
    event.stopPropagation();
    clear();
    const destination = copyTarget(event);
    if (destination) {
      unhighlight();
      if (state.dragItems?.length || (osFilesDragged(event) && window.filnioFiles?.pathForFile)) {
        target = event.target.closest(".favorite-open");
        target.classList.add("drop-target");
        nodes.dropOverlayText.textContent = destination + " にコピー";
        nodes.dropOverlay.classList.remove("hidden");
        event.dataTransfer.dropEffect = "copy";
      } else event.dataTransfer.dropEffect = "none";
      return;
    }
    const allowed = !event.target.closest(".favorite-row") &&
      (folders().length > 0 || (osFilesDragged(event) && window.filnioFiles?.pathForFile));
    favorites.classList.toggle("pin-target",Boolean(allowed));
    event.dataTransfer.dropEffect = allowed ? "copy" : "none";
  };
  favorites.addEventListener("dragenter",dropOver);
  favorites.addEventListener("dragover",dropOver);
  const unhighlight = () => favorites.classList.remove("pin-target");
  favorites.addEventListener("dragleave",event => { if (!favorites.contains(event.relatedTarget)) unhighlight(); });
  window.addEventListener("dragend",unhighlight);
  window.addEventListener("blur",unhighlight);
  favorites.addEventListener("drop",event => {
    if (event.defaultPrevented) return;
    event.preventDefault();
    event.stopPropagation();
    clear();
    unhighlight();
    const destination = copyTarget(event);
    if (destination) {
      const items = state.dragItems;
      state.dragItems = null;
      const transfer = items?.[0]?.side==="remote"
        ? startTransfer({direction:"download",items,destinationDir:destination,label:"お気に入りへコピー"})
        : items?.length ? copyLocalPaths(items.map(e=>e.path),destination)
        : handleOsDrop(event.dataTransfer,destination,"local");
      void transfer.then(()=>panes.peerRefresh()).catch(error=>toast(error.message,true));
      return;
    }
    if (event.target.closest(".favorite-row")) return;
    const paths = state.dragItems ? folders().map(e=>e.path)
      : Array.from(event.dataTransfer.files).map(file=>window.filnioFiles?.pathForFile(file)).filter(Boolean);
    state.dragItems = null;
    if (paths.length) void window.filnioFavorites.pinFolders(paths);
    else toast("フォルダを指定してください");
  });
  const over = event => {
    if (!osFilesDragged(event)) return;
    event.preventDefault();
    const dest = externalDropTarget(event.target);
    event.dataTransfer.dropEffect = dest ? "copy" : "none";
    if (!dest) { clear(); return; }
    if (target === dest.element) return;
    clear();
    target = dest.element;
    target.classList.add("drop-target");
    nodes.dropOverlayText.textContent = dest.label + (dest.side === "remote" ? " にアップロード" : " にコピー");
    nodes.dropOverlay.classList.remove("hidden");
  };
  window.addEventListener("dragenter",over);
  window.addEventListener("dragover",over);
  window.addEventListener("dragleave",event => { if (!event.relatedTarget) clear(); });
  window.addEventListener("dragend",clear);
  window.addEventListener("blur",clear);
  window.addEventListener("drop", async event => {
    if (!osFilesDragged(event)) return;
    event.preventDefault();
    const dest = externalDropTarget(event.target);
    clear();
    if (!dest) return;
    try { await handleOsDrop(event.dataTransfer,dest.path,dest.side); }
    catch (error) { toast(error.message,true); }
  });
}

async function handleOsDrop(dataTransfer, destination, side) {
  if (side === "home") return;
  const paths = Array.from(dataTransfer.files || []).map(file => window.filnioFiles?.pathForFile(file)).filter(Boolean);
  if (!paths.length) {
    toast("ドロップされた項目のパスを取得できませんでした（ブラウザモードでは非対応）", true);
    return;
  }
  if (side === "remote") {
    if (!state.sessionId) {
      toast("先にサーバーへ接続してください", true);
      return;
    }
    const items = paths.map((entryPath) => ({ path: entryPath }));
    await startTransfer({ direction: "upload", items, destinationDir: destination, label: `アップロード (${items.length})` });
  } else {
    await copyLocalPaths(paths, destination);
  }
}

async function copyLocalPaths(paths, destination) {
  const items = paths.map(path=>({path,name:path.split(path.startsWith("/")?"/":"\\").filter(Boolean).pop()}));
  const plan = await prepareLocal(api,items,destination,false);
  if (plan?.length) await enqueueLocal(api,plan,destination);
}

function renderEntry(entry) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = `file-entry ${entry.type}`;
  if (isImage(entry) || isVideo(entry) || serverPreviewable(entry)) button.classList.add("media-entry");
  button.title = entry.name;
  button.dataset.key = entryKey(entry);
  if (entry.type === "directory") button.dataset.path = entry.path;

  const thumb = document.createElement("span");
  thumb.className = "thumb";
  if (entry.providerManaged || (entry.cloud && !entry.cloud.complete)) {
    thumb.append(fileGlyph(entry));
  } else if (isImage(entry)) {
    const img = document.createElement("img");
    img.loading = "lazy";
    img.decoding = "async";
    img.addEventListener("error", () => img.replaceWith(fileGlyph(entry)), {once:true});
    setLazyMediaSource(img, mediaUrl(entry));
    thumb.append(img);
  } else if (entry.type === "file" && serverPreviewable(entry)) {
    // Decoded thumbnail (RED R3D via REDline, other RAW/odd codecs via ffmpeg).
    const img = document.createElement("img");
    img.loading = "lazy";
    img.decoding = "async";
    img.addEventListener("error", () => {
      img.remove();
      thumb.prepend(fileGlyph(entry));
    });
    setLazyMediaSource(img, thumbnailUrl(entry));
    thumb.append(img);
    if (isRawVideo(entry)) {
      const badge = document.createElement("span");
      badge.className = "raw-badge";
      badge.textContent = "RAW";
      thumb.append(badge);
    }
  } else {
    thumb.append(fileGlyph(entry));
  }

  if (isAudio(entry) || isVideo(entry)) {
    const play = icon("play_arrow");
    play.classList.add("hover-play");
    play.title = "再生";
    play.addEventListener("click", (event) => {
      event.stopPropagation();
      openEntry(entry);
    });
    thumb.append(play);
  }
  const name = document.createElement("span");
  name.className = "name";
  name.textContent = entry.name;
  const size = document.createElement("span");
  size.className = "meta size";
  size.textContent = entry.type === "directory" ? "—" : formatBytes(entry.size);
  const modified = document.createElement("span");
  modified.className = "meta modified";
  modified.textContent = formatDate(entry[nodes.listHead.querySelector("[data-date-column]").dataset.sort+"At"]);
  const kind = document.createElement("span");
  kind.className = "meta kind";
  kind.textContent = kind.title = kindFor(entry);
  const badge = document.createElement("span");
  badge.className = "grid-badge";
  badge.textContent = entry.type === "directory" ? "" : formatBytes(entry.size);
  const check = document.createElement("span");
  check.className = "selection-check material-symbols-outlined";
  check.textContent = "check";
  check.setAttribute("aria-hidden","true");

  button.append(thumb, name, modified, size, kind, badge, check);
  organizer.decorate(entry,name);
  const indicator = storageIndicator(entry);
  if (indicator) button.append(indicator);
  if (entry.type === "directory") {
    button.addEventListener("auxclick", event => {
      if (event.button === 1) { event.preventDefault(); openFolderTab(entry); }
    });
  }
  button.addEventListener("click", (event) => {
    if (event.shiftKey && state.selectionAnchor) {
      selectRangeTo(entry, !(event.ctrlKey || event.metaKey));
      return;
    }
    if (event.ctrlKey || event.metaKey || (event.target === check && state.selected.size > 1)) {
      state.selectionAnchor = entryKey(entry);
      toggleSelection(entry);
      return;
    }
    state.selectionAnchor = entryKey(entry);
    state.selected.clear();
    toggleSelection(entry, true);
  });
  button.addEventListener("dblclick", event => {
    if (event.target !== check && !event.ctrlKey && !event.metaKey && !event.shiftKey) openEntry(entry);
  });
  button.addEventListener("contextmenu", (event) => {
    event.preventDefault();
    event.stopPropagation();
    showEntryActions(entry, event.clientX || event.clientY ? event : button);
  });
  // In-app drag & drop: drag rows onto folder rows (or sidebar folders).
  // Same-side only; cross-side transfers go through copy/paste (transfer queue).
  button.draggable = true;
  button.addEventListener("pointerdown", event => {
    if (event.button !== 0 || !event.shiftKey || state.current.side !== "local" || !window.filnioFiles) return;
    const startX = event.clientX;
    const startY = event.clientY;
    const files = (state.selected.has(entryKey(entry)) ? selectedEntries() : [entry]).map(item => item.path);
    const listeners = new AbortController();
    const cleanup = () => {
      button.draggable = true;
      listeners.abort();
    };
    button.draggable = false;
    const options = {capture:true, signal:listeners.signal};
    window.addEventListener("pointermove", move => {
      if (move.pointerId !== event.pointerId) return;
      if (!(move.buttons & 1) || !move.shiftKey) return cleanup();
      if (Math.hypot(move.clientX - startX, move.clientY - startY) < 6) return;
      cleanup();
      move.preventDefault();
      window.filnioFiles.dragOut(files);
    }, options);
    for (const type of ["pointerup", "pointercancel", "blur"]) window.addEventListener(type, cleanup, options);
  });
  button.addEventListener("dragstart", (event) => {
    const items = state.selected.has(entryKey(entry)) ? selectedEntries() : [entry];
    if (event.shiftKey && state.current.side === "local" && window.filnioFiles) {
      event.preventDefault();
      window.filnioFiles.dragOut(items.map(item => item.path));
      return;
    }
    state.dragItems = items.map((item) => ({ path: item.path, name: item.name, type: item.type, side: state.current.side }));
    event.dataTransfer.setData("application/x-filehub", "1");
    event.dataTransfer.effectAllowed = "copyMove";
  });
  button.addEventListener("dragend", () => {
    state.dragItems = null;
    clearDropHighlight();
  });
  if (entry.type === "directory") {
    button.addEventListener("dragover", (event) => {
      if (!internalDropAllowed(entry.path)) return;
      event.preventDefault();
      event.stopPropagation();
      event.dataTransfer.dropEffect = copyDrop(event) ? "copy" : "move";
      button.classList.add("drop-target");
    });
    button.addEventListener("dragleave", event => { if (!button.contains(event.relatedTarget)) button.classList.remove("drop-target"); });
    button.addEventListener("drop", (event) => {
      if (!internalDropAllowed(entry.path)) return;
      event.preventDefault();
      event.stopPropagation();
      button.classList.remove("drop-target");
      void dropDragItemsInto(entry.path, copyDrop(event));
    });
  }
  return button;
}

function internalDropAllowed(destDir) {
  if (!state.dragItems?.length) return false;
  if (state.dragItems[0].side !== state.current.side) return false;
  const windows = state.current.side === "local" && (destDir.includes("\\\\") || /^[A-Za-z]:/.test(destDir));
  const normalize = value => windows ? value.replaceAll("\\","/").toLowerCase() : value;
  const destination = normalize(destDir);
  return !state.dragItems.some(item => {
    const source = normalize(item.path);
    return source === destination || (item.type === "directory" && destination.startsWith(source + "/"));
  });
}

function clearDropHighlight() {
  document.querySelectorAll(".drop-target").forEach((el) => el.classList.remove("drop-target"));
}

async function dropDragItemsInto(destDir, copy) {
  const items = state.dragItems || [];
  const request = state.paneRequest, side = state.current.side, sessionId = state.sessionId;
  state.dragItems = null;
  if (side==="local") {
    try {
      const plan = await prepareLocal(api,items,destDir,!copy);
      if (plan?.length) await enqueueLocal(api,plan,destDir,!copy);
    } catch (error) { toast(error.message,true); }
    return;
  }
  let ok = 0;
  for (const item of items) {
    const targetPath = joinTargetPath(destDir, item.name);
    if (targetPath === item.path) continue;
    try {
      await api(copy ? "/api/copy" : "/api/move", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ side, sessionId, from: item.path, to: targetPath, type: item.type })
      });
      ok += 1;
    } catch (error) {
      toast(`${item.name}: ${error.message}`, true);
    }
  }
  if (ok) {
    toast(`${ok}件${copy ? "コピー" : "移動"}しました`);
    if (request !== state.paneRequest || state.openingFolder) return;
    clearSelection(false);
    await loadPane(state.current.path, { side: state.current.side, title: state.current.title, skipRecent: true });
  }
}

async function loadPane(path, options = {}) {
  const side = options.side || state.current.side || "local";
  if (side === "remote" && !state.sessionId) {
    toast("先にサーバーへ接続してください", true);
    return;
  }
  const request = ++state.paneRequest;
  state.openingFolder = true;
  syncFileCommands();
  try {
    const params = new URLSearchParams({ path: path || "" });
    if (side === "remote") params.set("sessionId", state.sessionId);
    if (side === "local" && options.refresh) params.set("refresh","1");
    const payload = await api(`/api/${side}/list?${params}`);
    if (request !== state.paneRequest) return;
    state.openingFolder = false;
    const changed = state.current.side !== side || state.current.path !== payload.path;
    if (!changed && !options.peerRefresh) panes.samePath();
    if (!options.skipHistory && changed) {
      pushCurrentHistory();
    }
    if (changed) resetSearch();
    state.current = {
      side,
      path: payload.path,
      parent: payload.parent,
      title: options.title || titleFromPath(payload.path),
      entries: payload.entries || []
    };
    if (changed && !options.view) {
      state.sort = payload.sortPreference?.key || "name";
      state.sortDir = payload.sortPreference?.dir || "asc";
      renderSortHeader();
    }
    if (!options.skipRecent) {
      recordRecentPlace({
        side,
        path: payload.path,
        title: state.current.title,
        label: state.current.title,
        remoteLabel: side === "remote" ? state.remoteLabel : "",
        serverId: side === "remote" ? state.remoteConnection?.serverId : "",
        configHost: side === "remote" ? state.remoteConnection?.configHost : ""
      });
    }
    clearSelection(false);
    restoreView(options.view);
    updateChrome();
    renderRows();
    if (changed || options.view) positionView(options.view);
  } catch (error) {
    if (request !== state.paneRequest) return;
    state.openingFolder = false;
    syncFileCommands();
    panes.update();
    toast(error.message, true);
  }
}

function titleFromPath(pathValue) {
  if (!pathValue || pathValue === "/") return state.current.side === "remote" ? state.remoteLabel || "Remote" : "Files";
  const normalized = pathValue.replace(/[\\/]+$/, "");
  return normalized.split(/[\\/]/).pop() || normalized;
}

function openLocation(location) {
  closeSidebarOnNarrow();
  loadPane(location.path, { side: "local", title: location.label });
}

function openEntry(entry) {
  if(entry.cloud?.state==='conflict') {toast(entry.cloud.error,true);return;}
  if (entry.type === "directory") return loadPane(entry.path, { side: state.current.side, title: entry.name });
  if (isImage(entry)) return openImage(entry);
  if (isVideo(entry) || isAudio(entry)) return openMedia(entry);
  if (isText(entry) || fileExt(entry) === "pdf") return openDocument(entry);
  if (state.current.side === "local") {
    api("/api/local/open", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ path: entry.path })
    }).catch(error => toast(error.message, true));
  } else {
    window.open(mediaUrl(entry), "_blank");
  }
}

function queueTrack(entry) {
  return { ...entry, playbackUrl: mediaUrl(entry), proxy: serverPreviewable(entry) };
}

function currentMediaPlaylist(entry) {
  const tracks = visibleEntries().filter((item) => item.type === "file" && (isVideo(item) || isAudio(item))).map(queueTrack);
  if (!tracks.some((track) => track.playbackUrl === mediaUrl(entry))) tracks.push(queueTrack(entry));
  return tracks;
}

function editPath() {
  $("#pathbar").classList.add("editing-path");
  nodes.pathInput.focus();
  nodes.pathInput.select();
}

function quickInfo(entry) {
  openViewer(entry);
  nodes.mediaControls.classList.add("hidden");
  const panel = document.createElement("section");
  panel.className = "quick-info";
  const heading = document.createElement("h2");
  const details = document.createElement("p");
  details.textContent = [kindFor(entry), entry.type === "file" ? formatBytes(entry.size) : "", formatDate(entry.modifiedAt)].filter(Boolean).join("  ·  ");
  const pre = document.createElement("pre");
  panel.append(heading, details, pre);
  nodes.viewerBody.append(panel);
  const signal = state.quickLook.controller.signal;
  if (entry.type === "directory") {
    heading.textContent = entry.name;
    const params=new URLSearchParams({path:entry.path});
    if (state.current.side==="remote") params.set("sessionId",state.sessionId);
    pre.textContent="読み込み中…";
    api("/api/"+state.current.side+"/list?"+params,{signal}).then(data=>{
      if (signal.aborted) return;
      details.textContent=data.entries.length+"件  ·  "+entry.path;
      pre.textContent=data.entries.slice(0,120).map(item=>item.name+(item.type==="directory"?"/":"")).join("\n") || "空のフォルダー";
    }).catch(()=>{ if (!signal.aborted) pre.textContent=entry.path; });
    return;
  }
  heading.textContent = "読み込み中…";
  inspectFile(entry,mediaUrl(entry),fileExt(entry),signal).then(result => {
    if (signal.aborted) return;
    panel.dataset.layout=result.layout || "data";
    heading.textContent = result.title;
    pre.textContent = result.text;
  }).catch(() => { if (!signal.aborted) {heading.textContent="読み込みできませんでした"; pre.textContent=entry.path;} });
  if (state.current.side === "local" && ["psd","heic","heif","tif","tiff","ai","eps","rtf","pages","key","numbers","nef","cr3","dng"].includes(fileExt(entry))) {
    window.filnioFiles?.thumbnail(entry.path).then(url => {
      if (!url || signal.aborted) return;
      const img = document.createElement("img");
      img.className = "system-thumbnail";
      img.alt = entry.name;
      img.src = url;
      panel.prepend(img);
    }).catch(()=>{});
  }
}

function showQuickLook(entry) {
  const row=nodes.fileRows.querySelector('[data-key="' + CSS.escape(entryKey(entry)) + '"]');
  if (!row) return;
  if (state.quickLook) closeViewer(true);
  if (!state.selected.has(entryKey(entry)) || state.selected.size !== 1) {
    clearSelection(false);
    state.selectionAnchor=entryKey(entry);
    toggleSelection(entry,true);
  }
  const entries=visibleEntries();
  const index=entries.findIndex(item=>entryKey(item)===entryKey(entry));
  state.quickLook={row,entry,media:entry.type==="file" && (isAudio(entry)||isVideo(entry)),controller:new AbortController()};
  const nav=$("#quickNav");
  nav.hidden=false;
  $("#quickCount").textContent=(index+1)+" / "+entries.length;
  $("#quickPrev").disabled=index<=0;
  $("#quickNext").disabled=index>=entries.length-1;
  if (entry.type==="directory") quickInfo(entry);
  else if (isText(entry) || fileExt(entry)==="pdf") openDocument(entry);
  else if (isImage(entry)) openImage(entry);
  else if (isVideo(entry) || isAudio(entry)) openMedia(entry);
  else quickInfo(entry);
  nodes.viewer.classList.add("quick-window");
  nodes.viewer.setAttribute("role","dialog");
  nodes.viewer.setAttribute("aria-modal","true");
  $("#app").inert=true;
  $("#viewerCloseBtn").focus({preventScroll:true});
}

function stepQuickLook(delta) {
  if (!state.quickLook) return;
  const entries=visibleEntries();
  const index=entries.findIndex(e=>entryKey(e)===entryKey(state.quickLook.entry));
  const next=entries[index+delta];
  if (index>=0 && next) showQuickLook(next);
}

function openViewer(entry) {
  nodes.viewer.classList.remove("hidden");
  nodes.viewer.classList.remove("viewer-video-mode", "viewer-audio-mode", "viewer-document-mode", "viewer-image-mode");
  nodes.viewerSaveBtn.classList.add("hidden");
  nodes.viewerTitle.textContent = entry.name;
  nodes.viewerBody.replaceChildren();
}

function openImage(entry) {
  openViewer(entry);
  nodes.viewer.classList.add("viewer-image-mode");
  nodes.mediaControls.classList.add("hidden");
  const img = document.createElement("img");
  img.className = "viewer-image";
  img.alt=entry.name;
  img.addEventListener("error",()=>{ if (state.quickLook?.entry === entry && img.isConnected) quickInfo(entry); },{once:true});
  img.src = mediaUrl(entry);
  nodes.viewerBody.append(img);
}

async function openDocument(entry) {
  openViewer(entry);
  nodes.viewer.classList.add("viewer-document-mode");
  nodes.mediaControls.classList.add("hidden");
  if (fileExt(entry) === "pdf") {
    const frame = document.createElement("iframe");
    frame.src = mediaUrl(entry);
    nodes.viewerBody.append(frame);
    return;
  }
  const pre = document.createElement("pre");
  pre.textContent = "読み込み中...";
  nodes.viewerBody.append(pre);
  try {
    const truncated = entry.size > 256 * 1024;
    const response = await fetch(mediaUrl(entry), {signal:state.quickLook?.controller.signal, headers:truncated ? {Range:"bytes=0-262143"} : {}});
    if (!response.ok) throw new Error("テキストを読み込めませんでした。");
    pre.textContent = await response.text() + (truncated ? "\n…（先頭256 KiBを表示）" : "");
  } catch (error) {
    pre.textContent = error.message;
  }
}

function openMedia(entry, autoplay = true, queueIndex = null) {
  openViewer(entry);
  nodes.viewer.classList.add(isVideo(entry) ? "viewer-video-mode" : "viewer-audio-mode");
  nodes.mediaControls.classList.remove("hidden");
  if (queueIndex == null) {
    state.media.playlist = currentMediaPlaylist(entry);
    queueIndex = state.media.playlist.findIndex((track) => track.playbackUrl === mediaUrl(entry));
  }
  state.media.index = queueIndex;
  entry = state.media.playlist[queueIndex];
  state.media.entry = entry;
  state.media.minimized = false;

  const element = document.createElement(isVideo(entry) ? "video" : "audio");
  element.className = isVideo(entry) ? "viewer-video" : "viewer-audio";
  let needsProxy = entry.proxy;
  const localVideo = isVideo(entry) && state.current.side === "local";
  element.src = needsProxy ? proxyUrl(entry) : entry.playbackUrl;
  element.controls = false;
  element.autoplay = autoplay;
  element.preload = "metadata";
  const overlay = document.createElement("div");
  overlay.className = "media-loading";
  const label = document.createElement("span");
  overlay.append(label);
  if (needsProxy) label.textContent = "再生用プレビューを準備しています…";
  element.addEventListener("loadeddata", () => overlay.remove());
  element.addEventListener("error", async () => {
    if (!element.isConnected || state.media.element !== element) return;
    const media = await api("/api/media/tools").catch(() => ({}));
    if (!element.isConnected || state.media.element !== element) return;
    if (localVideo && !needsProxy && media.ffmpeg) {
      needsProxy = true;
      label.textContent = "拡張再生で開いています…";
      element.src = proxyUrl(entry);
    } else {
      label.textContent = localVideo && !media.ffmpeg ? "この動画を開くには拡張再生を追加してください。" :
        isRawVideo(entry) && !media.redline ? "このRAW形式にはREDlineが必要です。" : "この形式を再生できませんでした。";
      if (localVideo && !media.ffmpeg && !overlay.querySelector("button")) {
        const settings = document.createElement("button");
        settings.textContent = "拡張再生の設定";
        settings.addEventListener("click", openSettingsDialog);
        overlay.append(settings);
      }
    }
    if (state.quickLook && !overlay.querySelector(".inspect-bytes")) {
      const details=document.createElement("button");
      details.className="inspect-bytes";
      details.textContent="ファイルの内容を確認";
      details.onclick=()=>quickInfo(state.quickLook.entry);
      overlay.append(details);
    }
    nodes.viewerBody.append(overlay);
  });
  element.playbackRate = state.media.speed;
  element.addEventListener("timeupdate", syncMediaUi);
  element.addEventListener("loadedmetadata", syncMediaUi);
  element.addEventListener("play", syncMediaUi);
  element.addEventListener("pause", syncMediaUi);
  element.addEventListener("ended", () => {
    if (state.media.repeat === "one") {
      element.currentTime = 0;
      element.play().catch(() => {});
    } else if (state.media.repeat === "all" || state.media.index + 1 < state.media.playlist.length) {
      nextMedia();
    }
  });
  element.addEventListener("dblclick", async () => {
    if (document.fullscreenElement) return exitViewerFullscreen();
    try {
      await nodes.viewer.requestFullscreen?.();
    } catch {
      if (element.isConnected) toast("全画面表示に切り替えられませんでした。", true);
      return;
    }
    // Close or Quick Look navigation can race the native fullscreen transition.
    if (!element.isConnected || nodes.viewer.classList.contains("hidden")) exitViewerFullscreen();
  });
  element.addEventListener("contextmenu", (event) => {
    event.preventDefault();
    showPlaybackActions(event);
  });
  let pressTimer = null;
  let speedBeforeHold = null;
  element.addEventListener("pointerdown", () => {
    pressTimer = setTimeout(() => {
      speedBeforeHold = state.media.speed;
      if (state.media.element) state.media.element.playbackRate = 2;
      toast("2x");
    }, 450);
  });
  const endHold = () => {
    clearTimeout(pressTimer);
    if (speedBeforeHold != null) {
      if (state.media.element) state.media.element.playbackRate = speedBeforeHold;
      speedBeforeHold = null;
      syncMediaUi();
    }
  };
  element.addEventListener("pointerup", endHold);
  element.addEventListener("pointerleave", endHold);
  element.addEventListener("pointercancel", endHold);

  state.media.element?.pause();
  state.media.element = element;
  nodes.viewerBody.replaceChildren();
  if (isAudio(entry)) {
    const audioArt = document.createElement("div");
    audioArt.className = "audio-art";
    audioArt.append(icon("music_note"));
    const title = document.createElement("strong");
    title.textContent = entry.name;
    audioArt.append(title, element);
    nodes.viewerBody.append(audioArt);
  } else {
    nodes.viewerBody.append(element);
    if (needsProxy) nodes.viewerBody.append(overlay);
  }
  syncMediaUi();
  renderMediaQueue();
}

function syncMediaUi() {
  const media = state.media.element;
  if (!media) return;
  nodes.mediaCurrent.textContent = formatTime(media.currentTime);
  nodes.mediaDuration.textContent = formatTime(media.duration);
  nodes.mediaSeek.value = media.duration ? Math.round((media.currentTime / media.duration) * 1000) : 0;
  const playIcon = media.paused ? "play_arrow" : "pause";
  nodes.playPauseBtn.querySelector("span").textContent = playIcon;
  nodes.miniPlayBtn.querySelector("span").textContent = playIcon;
  nodes.speedSelect.value = String(state.media.speed);
  nodes.repeatBtn.classList.toggle("active", state.media.repeat !== "off");
  nodes.repeatBtn.title = nodes.repeatBtn.ariaLabel = repeatLabel();
  nodes.repeatBtn.querySelector("span").textContent = state.media.repeat === "one" ? "repeat_one" : "repeat";
  nodes.queueToggleBtn.classList.toggle("active", state.media.queueOpen);
  nodes.mediaQueue.classList.toggle("hidden", !state.media.queueOpen);
  nodes.mediaKind.textContent = isVideo(state.media.entry || {}) ? "動画" : "音楽";
  nodes.mediaNowTitle.textContent = state.media.entry?.name || "";
  nodes.mediaNowMeta.textContent = `${state.media.index + 1 || 1} / ${state.media.playlist.length || 1}  ${repeatLabel()}  ${state.media.speed}x`;
  nodes.miniTitle.textContent = state.media.entry?.name || "";
  nodes.miniMeta.textContent = `${formatTime(media.currentTime)} / ${formatTime(media.duration)}  ${state.media.speed}x`;
  nodes.miniPlayer.classList.toggle("hidden", !state.media.entry || (!state.media.minimized && !nodes.viewer.classList.contains("hidden")));
}

function renderMediaQueue() {
  const playlist = state.media.playlist || [];
  nodes.mediaQueue.replaceChildren(...playlist.map((entry, index) => {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "queue-item";
    button.classList.toggle("active", index === state.media.index);
    button.append(icon(index === state.media.index ? "equalizer" : entryIcon(entry)));
    const text = document.createElement("span");
    text.textContent = entry.name;
    const meta = document.createElement("small");
    meta.textContent = `${formatBytes(entry.size)} ${index === state.media.index ? "再生中" : ""}`.trim();
    const content = document.createElement("div");
    content.append(text, meta);
    button.append(content);
    button.addEventListener("click", () => openMedia(entry, true, index));
    const row = document.createElement("div");
    row.className = "queue-row";
    row.draggable = true;
    row.addEventListener("dragstart", (event) => event.dataTransfer.setData("application/x-filnio-track", String(index)));
    row.addEventListener("dragover", (event) => {
      if (event.dataTransfer.types.includes("application/x-filnio-track")) event.preventDefault();
    });
    row.addEventListener("drop", (event) => {
      const value = event.dataTransfer.getData("application/x-filnio-track");
      if (!/^\d+$/.test(value)) return;
      event.preventDefault();
      moveQueueTrack(Number(value), index);
    });
    row.append(button);
    for (const [label, symbol, action, disabled] of [
      ["前へ", "arrow_upward", () => moveQueueTrack(index, index - 1), index === 0],
      ["後ろへ", "arrow_downward", () => moveQueueTrack(index, index + 1), index === playlist.length - 1],
      ["キューから外す", "close", () => removeQueueTrack(index), false]
    ]) {
      const control = document.createElement("button");
      control.type = "button";
      control.title = label;
      control.setAttribute("aria-label", entry.name + " · " + label);
      control.disabled = disabled;
      control.append(icon(symbol));
      control.addEventListener("click", action);
      row.append(control);
    }
    return row;
  }));
}

function moveQueueTrack(from, to) {
  const tracks = state.media.playlist;
  if (from < 0 || from >= tracks.length || to < 0 || to >= tracks.length || from === to) return;
  tracks.splice(to, 0, tracks.splice(from, 1)[0]);
  state.media.index = tracks.indexOf(state.media.entry);
  renderMediaQueue();
  syncMediaUi();
}

function removeQueueTrack(index) {
  const tracks = state.media.playlist;
  const [removed] = tracks.splice(index, 1);
  if (!tracks.length) return closeViewer(true);
  if (removed === state.media.entry) {
    const next = Math.min(index, tracks.length - 1);
    return openMedia(tracks[next], !state.media.element.paused, next);
  }
  state.media.index = tracks.indexOf(state.media.entry);
  renderMediaQueue();
  syncMediaUi();
}

function enqueueTrack(entry, next) {
  const tracks = state.media.playlist;
  tracks.splice(next ? state.media.index + 1 : tracks.length, 0, queueTrack(entry));
  renderMediaQueue();
  syncMediaUi();
  toast(next ? "次に再生します" : "キューの末尾に追加しました");
}

function formatTime(value) {
  if (!Number.isFinite(value)) return "0:00";
  const total = Math.max(0, Math.floor(value));
  const min = Math.floor(total / 60);
  const sec = String(total % 60).padStart(2, "0");
  return `${min}:${sec}`;
}

function exitViewerFullscreen() {
  if (document.fullscreenElement !== nodes.viewer) return;
  document.exitFullscreen().catch(() => {
    if (document.fullscreenElement === nodes.viewer) toast("Escキーで全画面表示を解除してください。", true);
  });
}

function closeViewer(stop = false) {
  // Hiding the fullscreen element alone leaves the rest of the document inert.
  exitViewerFullscreen();
  if (state.quickLook) {
    const {row, media} = state.quickLook;
    state.quickLook.controller.abort();
    state.quickLook = null;
    $("#app").inert=false;
    nodes.viewer.removeAttribute("aria-modal");
    nodes.viewer.removeAttribute("role");
    $("#quickNav").hidden=true;
    nodes.viewer.classList.remove("quick-window");
    stop = media;
    if (row.isConnected) row.focus({preventScroll:true});
  }
  nodes.viewerSaveBtn.classList.add("hidden");
  nodes.viewerSaveBtn.classList.remove("dirty");
  nodes.viewer.classList.add("hidden");
  if (stop && state.media.element) {
    state.media.element.pause();
    state.media.element.removeAttribute("src");
    state.media.element.load();
    state.media.element = null;
    state.media.entry = null;
    nodes.miniPlayer.classList.add("hidden");
  } else if (state.media.entry) {
    state.media.minimized = true;
    syncMediaUi();
  }
}

function togglePlay() {
  const media = state.media.element;
  if (!media) return;
  if (media.paused) media.play().catch((error) => toast(error.message, true));
  else media.pause();
  syncMediaUi();
}

function applySpeed() {
  localStorage.setItem("filnio.mediaSpeed", String(state.media.speed));
  if (state.media.element) state.media.element.playbackRate = state.media.speed;
  syncMediaUi();
}

function seekBy(seconds) {
  if (!state.media.element) return;
  state.media.element.currentTime = Math.max(0, Math.min(state.media.element.duration || 0, state.media.element.currentTime + seconds));
}

function repeatLabel() {
  return {off: "リピートなし", one: "1曲リピート", all: "全体リピート"}[state.media.repeat];
}

function cycleRepeat() {
  state.media.repeat = {off: "one", one: "all", all: "off"}[state.media.repeat];
  localStorage.setItem("filnio.repeatMode", state.media.repeat);
  syncMediaUi();
}

function nextMedia(delta = 1) {
  if (!state.media.playlist.length) return;
  const nextIndex = (state.media.index + delta + state.media.playlist.length) % state.media.playlist.length;
  openMedia(state.media.playlist[nextIndex], true, nextIndex);
}

let extracting = false;
function archiveActions(entries) {
  const archives = entries.filter(entry => entry.type === "file" && /\.(zipx?|7z|rar|tar(?:\.(gz|bz2|xz|zst))?|tgz|tbz2?|txz|tzst|cab|cpio)$/i.test(entry.name));
  if (state.current.side !== "local" || !entries.length) return [];
  const zip = ["ZIPに圧縮…",async()=>{
    if (extracting) return toast("圧縮または展開中です。");
    const folder=state.current;
    const value=await askText({title:"ZIPに圧縮",label:"ファイル名",value:entries.length===1?entries[0].name+".zip":"アーカイブ.zip",submitLabel:"圧縮"});
    if (!value?.trim() || state.current!==folder) return;
    if (entries.some(e=>e.providerManaged || (e.cloud && !e.cloud.complete) || e.type==="directory") &&
        !await askConfirm({message:"フォルダの中も圧縮します。クラウド上のファイルは端末にダウンロードされる場合があります。",confirmLabel:"圧縮"})) return;
    if (extracting || state.current!==folder) return;
    extracting=true;
    try {
      const name=/\.zip$/i.test(value.trim())?value.trim():value.trim()+".zip";
      toast("圧縮中　"+name);
      const result=await api("/api/local/archive",{method:"POST",headers:{"Content-Type":"application/json"},
        body:JSON.stringify({paths:entries.map(e=>e.path),name})});
      if (state.current===folder) await loadPane(folder.path,{side:"local",skipRecent:true});
      toast(name+" を作成しました（"+result.files+"ファイル）");
    } catch(error) {toast(error.message,true);} finally {extracting=false;}
  }];
  if (!archives.length) return [zip];
  return [zip,[archives.length === 1 ? "個別フォルダーに展開" : archives.length + "件を個別フォルダーに一括展開", async () => {
    if (extracting) return toast("展開中です。");
    extracting = true;
    const folder = state.current.path, results = [];
    try {
      for (const [i, entry] of archives.entries()) {
        toast("展開中 " + (i+1) + "/" + archives.length + "　" + entry.name);
        try {
          const result = await api("/api/local/extract", {method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({path:entry.path})});
          results.push(entry.name + " → " + result.destination + "（" + result.files + "ファイル）");
        } catch (error) { results.push(entry.name + "　展開できませんでした：" + error.message); }
      }
      if (state.current.side === "local" && state.current.path === folder) await loadPane(folder,{side:"local",skipRecent:true});
      nodes.infoTitle.textContent = "展開結果";
      nodes.infoBody.replaceChildren(...results.map(line => { const p=document.createElement("p"); p.textContent=line; return p; }));
      state.infoCopyText = results.join("\n");
      if (!nodes.infoDialog.open) nodes.infoDialog.showModal();
    } finally { extracting = false; }
  }]];
}

function showEntryActions(entry, anchor) {
  const resolvedAnchor = anchor || nodes.fileRows.querySelector(`[data-key="${CSS.escape(entryKey(entry))}"]`) || undefined;
  if (!state.selected.has(entryKey(entry))) {
    clearSelection(false);
    state.selectionAnchor = entryKey(entry);
    toggleSelection(entry,true);
  }
  nodes.fileRows.querySelector('[data-key="' + CSS.escape(entryKey(entry)) + '"]')?.focus({preventScroll:true});
  const selected = selectedEntries();
  if (selected.length > 1 && state.selected.has(entryKey(entry))) {
    showSelectionActions(resolvedAnchor);
    return;
  }
  showActions(entry.name,entryCommands(entry),resolvedAnchor);
}

function entryCommands(entry) {
  return [
    ...archiveActions([entry]),
    ...cloudActions([entry]),
    ...panes.menu([entry]),
    [entry.type === "directory" || isImage(entry) || isVideo(entry) || isAudio(entry) || isText(entry) || fileExt(entry) === "pdf" ? "開く" : state.current.side === "local" ? "既定のアプリで開く" : "ダウンロードして開く", () => openEntry(entry)],
    ...(entry.type === "directory" ? [["新しいタブで開く", () => openFolderTab(entry)]] : []),
    ...(entry.type === "directory" && state.current.side === "local" ? [window.filnioFavorites.action(entry.path)] : []),
    ...organizer.actions([entry]),
    ...(isAudio(entry) && state.media.entry ? [
      ["次に再生", () => enqueueTrack(entry, true)],
      ["キューの末尾へ", () => enqueueTrack(entry, false)]
    ] : []),
    ["情報", () => showInfoSheet([entry])],
    ["クイックルック", () => showQuickLook(entry)],
    ["コピー", () => setClipboard([entry], "copy")],
    ["移動", () => setClipboard([entry], "move")],
    ...(entry.type === "file" ? [["ダウンロード", () => window.open(mediaUrl(entry), "_blank")]] : []),
    ["名前を変更", () => renameEntry(entry)],
    ["削除", () => deleteEntry(entry)],
    ["パスをコピー", () => copyText(entry.path)]
  ];
}

function showPlaybackActions(anchor) {
  showActions("再生", [
    ["0.5x", () => { state.media.speed = 0.5; applySpeed(); }],
    ["1x", () => { state.media.speed = 1; applySpeed(); }],
    ["1.5x", () => { state.media.speed = 1.5; applySpeed(); }],
    ["2x", () => { state.media.speed = 2; applySpeed(); }],
    [repeatLabel() + " · 切り替え", cycleRepeat]
  ], anchor);
}

function showMainActions(anchor) {
  showActions("操作", [["操作を検索…",()=>organizer.palette()], ...mainCommands(anchor)], anchor);
}
function mainCommands(anchor) {
  const selected = selectedEntries();
  const actions = [
    ["新しいタブ", newFolderTab],
    [panes.active() ? "分割表示を終了" : "左右に分割", panes.toggleSplit],
    ...(state.current.side==="local" ? [["重複ファイルを探す",()=>findDuplicates(api,state.current.path,path=>loadPane(path,{side:"local"}))]] : []),
    ["転送履歴",()=>{state.transferTrayCollapsed=false;renderTransfers();if (!state.transfers.size) toast("転送履歴はありません");}],
    ["表示: リスト", () => setViewMode("list")],
    ["表示: グリッド", () => setViewMode("grid")],
    ["表示: カラム", () => setViewMode("columns")],
    ["表示: ギャラリー", () => setViewMode("gallery")],
    ["すべて選択", selectAllVisible],
    ["サーバーへ接続", () => { resetConnectDialog(); nodes.connectDialog.showModal(); }],
    ["共有フォルダを追加", addNetworkPlace],
    ...(state.current.side==="remote" ? [["この場所で削除した項目を復元…",()=>restoreDeleted(anchor)]] : []),
    [`テーマ: ${THEME_LABELS[state.theme]}`, cycleTheme],
    ["設定", openSettingsDialog]
  ];
  if (state.sessionId && state.current.side !== "remote") actions.unshift([`${state.remoteLabel} に戻る`, () => loadPane("", {side:"remote", title:state.remoteLabel})]);
  if (state.clipboard.items.length && currentSideCanPaste()) {
    const crossSide = state.clipboard.items[0].side !== state.current.side;
    actions.unshift(["クリップボードをクリア", clearClipboard]);
    actions.unshift([`${crossSide ? "ここに転送" : "ここに貼り付け"} (${state.clipboard.items.length})`, pasteClipboard]);
  }
  if (selected.length) {
    actions.unshift(["選択項目の操作", () => showSelectionActions(anchor)]);
    actions.unshift(["選択をクリア", clearSelection]);
  }
  return actions;
}

async function openSettingsDialog() {
  try {
    const config = await api("/api/config");
    nodes.settingsUrlInput.value = config.lifeOsBaseUrl || "";
    nodes.settingsUrlInput.placeholder = config.defaultLifeOsBaseUrl || "https://example.test";
    nodes.settingsUrlInput.disabled = Boolean(config.envOverride);
    nodes.settingsTokenInput.value = "";
    nodes.settingsTokenInput.disabled = !config.canSaveToken;
    $("#settingsForgetRow").hidden = !config.hasSavedToken;
    $("#settingsForgetToken").checked = false;
    $("#settingsForgetToken").onchange = event => {
      nodes.settingsTokenInput.disabled = !config.canSaveToken || event.target.checked;
      nodes.settingsTokenInput.value = "";
    };
    nodes.settingsTokenState.textContent = [
      config.envOverride ? "配布URLは環境変数で固定されています。" : "",
      !config.canSaveToken ? "この環境ではトークンを保存できません。" :
      config.hasToken ? "トークン設定済み。変更するときだけ入力してください。" :
      config.hasSavedToken ? "保存済みのトークンはこの接続先では使用できません。" : "トークン未設定"
    ].filter(Boolean).join(" ");
    const media = config.media || {};
    nodes.settingsRedlineInput.value = "";
    nodes.settingsFfmpegInput.value = "";
    nodes.settingsRedlineInput.placeholder = media.redlinePath || "自動検出 (未検出)";
    nodes.settingsFfmpegInput.placeholder = media.ffmpegPath || "自動検出 (未検出)";
    nodes.settingsMediaState.textContent =
      `REDCINE-X (R3D): ${media.redline ? "検出済み ✓" : "未検出 — R3Dプレビュー不可"} / ffmpeg: ${media.ffmpeg ? "検出済み ✓" : "未検出"}`;
    const install = $("#installMediaAddon");
    install.hidden = media.ffmpeg || !media.installer;
    install.textContent = "FFmpegを追加（" + (media.installer || "") + "）";
    const archive = await api("/api/archive/tool");
    $("#archiveToolState").textContent = "解凍エンジン　" + (archive.path || "未検出");
    $("#chooseArchiveTool").disabled = $("#resetArchiveTool").disabled = !archive.selectable;
    if (!nodes.settingsDialog.open) nodes.settingsDialog.showModal();
  } catch (error) {
    toast(error.message, true);
  }
}

async function saveSettings() {
  try {
    const body = { lifeOsBaseUrl: nodes.settingsUrlInput.value.trim() };
    const token = nodes.settingsTokenInput.value.trim();
    if ($("#settingsForgetToken").checked) body.lifeOsApiToken = "";
    else if (token && !nodes.settingsTokenInput.disabled) body.lifeOsApiToken = token;
    if (nodes.settingsRedlineInput.value.trim()) body.redlinePath = nodes.settingsRedlineInput.value.trim();
    if (nodes.settingsFfmpegInput.value.trim()) body.ffmpegPath = nodes.settingsFfmpegInput.value.trim();
    await api("/api/config", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body)
    });
    nodes.settingsTokenInput.value = "";
    nodes.settingsDialog.close();
    toast("設定を保存しました");
    await loadBootstrap();
  } catch (error) {
    toast(error.message, true);
  }
}

async function addNetworkPlace() {
  const value = await askText({
    title: "ネットワーク場所を追加",
    label: "共有フォルダのパス",
    value: "\\\\server\\share",
    submitLabel: "追加"
  });
  if (!value) return;
  try {
    await api("/api/network-places", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ path: value })
    });
    await loadBootstrap();
    toast("ネットワーク場所を追加しました");
  } catch (error) {
    toast(error.message, true);
  }
}

function toggleSourcePane() {
  if (!state.clipboard.items.length) return;
  state.clipboard.split = !state.clipboard.split;
  renderPreviewPane();
}

function clipboardActions() {
  if (!state.clipboard.items.length || !currentSideCanPaste()) return [];
  const transfer = state.clipboard.items[0].side !== state.current.side;
  return [
    [transfer ? "ここに転送" : "ここに貼り付け", pasteClipboard],
    [state.clipboard.split ? "コピー元・移動元を隠す" : "コピー元・移動元を表示", toggleSourcePane],
    ["クリップボードをクリア", clearClipboard]
  ];
}

function showFolderActions(anchor) {
  clearSelection();
  state.selectionAnchor = "";
  nodes.fileRows.focus({preventScroll:true});
  showActions("", [
    ["新規フォルダ", makeFolder],
    ...clipboardActions(),
    ["すべて選択", selectAllVisible],
    ["リスト表示", () => setViewMode("list")],
    ["グリッド表示", () => setViewMode("grid")],
    ["カラム表示", () => setViewMode("columns")],
    ["ギャラリー表示", () => setViewMode("gallery")],
    ["表示オプション", () => $("#appearanceBtn").click()]
  ], anchor);
}

function renameSelection(items) {
  if (items.length === 1) return renameEntry(items[0]);
  if (!items.length) return toast("項目を選択してください");
  const current = state.current;
  if (current.side !== "local") return toast("接続先では1件ずつ名前を変更してください");
  showBatchRename({items,current,api,toast,refresh:()=>{
    if (state.current.side === "local" && state.current.path === current.path) {
      return loadPane(current.path,{side:"local",title:current.title,skipRecent:true});
    }
  }});
}

function showSelectionActions(anchor) {
  const selected = selectedEntries();
  if (!selected.length) return;
  if (selected.length === 1) return showEntryActions(selected[0], anchor);
  showActions(selected.length+"件選択",selectionCommands(selected),anchor);
}

function selectionCommands(selected) {
  return [
    ...archiveActions(selected), ...cloudActions(selected),
    ...panes.menu(selected),
    ...organizer.actions(selected),
    ...(state.current.side === "local" ? [["一括で名前を変更",()=>renameSelection(selected)]] : []),
    ["コピー", () => setClipboard(selected,"copy")],
    ["移動", () => setClipboard(selected,"move")],
    ["情報", () => showInfoSheet(selected)],
    ["パスをコピー", copySelectedPaths],
    ["名前をコピー", copySelectedNames],
    ["選択をクリア", clearSelection],
    ["削除", deleteSelected]
  ];
}

// Cursor-anchored desktop context menu (replaces the mobile-style action sheet).
let menuOpener;
function closeContextMenu() {
  if (nodes.contextMenu.classList.contains("hidden")) return;
  const restore = nodes.contextMenu.contains(document.activeElement);
  nodes.contextMenu.classList.add("hidden");
  if (restore && menuOpener?.isConnected) menuOpener.focus({preventScroll:true});
  menuOpener=null;
  nodes.contextMenu.replaceChildren();
  window.removeEventListener("mousedown", contextMenuOutside, true);
  window.removeEventListener("resize", closeContextMenu);
}

function contextMenuOutside(event) {
  if (event.target instanceof Node && nodes.contextMenu.contains(event.target)) return;
  closeContextMenu();
}

function anchorPoint(anchor) {
  if (anchor && typeof anchor === "object") {
    if ("clientX" in anchor) return { x: anchor.clientX, y: anchor.clientY };
    if (anchor instanceof Element) {
      const rect = anchor.getBoundingClientRect();
      return { x: rect.left, y: rect.bottom + 4 };
    }
    if ("x" in anchor && "y" in anchor) return anchor;
  }
  return { x: window.innerWidth / 2, y: window.innerHeight / 3 };
}

function showActions(title, actions, anchor) {
  closeContextMenu();
  const menu = nodes.contextMenu;
  menuOpener=document.activeElement;
  if (title) {
    const head = document.createElement("span");
    head.className = "menu-title";
    head.textContent = title;
    menu.append(head);
  }
  for (const [label, action] of actions) {
    const button = document.createElement("button");
    button.type = "button";
    button.setAttribute("role", "menuitem");
    button.dataset.danger = isDangerAction(label) ? "true" : "false";
    button.append(icon(actionIconName(label)));
    const text = document.createElement("span");
    text.textContent = label;
    button.append(text);
    button.addEventListener("click", () => {
      closeContextMenu();
      action();
    });
    menu.append(button);
  }
  menu.classList.remove("hidden");
  const { x, y } = anchorPoint(anchor);
  const rect = menu.getBoundingClientRect();
  menu.style.left = `${Math.max(8, Math.min(x, window.innerWidth - rect.width - 8))}px`;
  menu.style.top = `${Math.max(8, Math.min(y, window.innerHeight - rect.height - 8))}px`;
  window.addEventListener("mousedown", contextMenuOutside, true);
  window.addEventListener("resize", closeContextMenu);
  menu.querySelector("button")?.focus();
}

function bindDialogBackdropClose(dialog) {
  let startedOnBackdrop = false;
  dialog.addEventListener("pointerdown", (event) => {
    startedOnBackdrop = event.target === dialog;
  });
  dialog.addEventListener("click", (event) => {
    if (startedOnBackdrop && event.target === dialog) dialog.close();
    startedOnBackdrop = false;
  });
}

function isDangerAction(label) {
  return /delete|trash|remove|削除|ゴミ箱/i.test(label);
}

function actionIconName(label) {
  if (/お気に入り/.test(label)) return "star";
  if (/新しいタブ/.test(label)) return "tab";
  const value = String(label || "").toLowerCase();
  if (/この端末に保持/.test(value)) return "push_pin";
  if (/自動整理/.test(value)) return "cloud_done";
  if (/端末の空き/.test(value)) return "cloud_queue";
  if (/delete|trash|remove|削除|ゴミ箱/.test(value)) return "delete";
  if (/copy|duplicate|コピー|複製/.test(value)) return "content_copy";
  if (/move|移動/.test(value)) return "drive_file_move";
  if (/rename|名前/.test(value)) return "edit";
  if (/download|ダウンロード/.test(value)) return "download";
  if (/upload|アップロード/.test(value)) return "upload";
  if (/paste|貼り付け/.test(value)) return "content_paste";
  if (/クリップボード/.test(value)) return "content_paste_off";
  if (/select|選択/.test(value)) return "check_circle";
  if (/info|情報/.test(value)) return "info";
  if (/list|リスト/.test(value)) return "view_list";
  if (/grid|グリッド/.test(value)) return "grid_view";
  if (/sort|名前順|更新|サイズ/.test(value)) return "sort";
  if (/folder|フォルダ/.test(value)) return "create_new_folder";
  if (/connect|接続|server|remote/.test(value)) return "cloud_sync";
  if (/path|パス/.test(value)) return "content_paste";
  if (/open|開く/.test(value)) return "open_in_new";
  if (/再生|0\.5x|1x|1\.5x|2x|リピート/.test(value)) return "play_circle";
  return "more_horiz";
}

function askConfirm({ title = "確認", message, confirmLabel = "OK", danger = false }) {
  if (nodes.confirmDialog.open) return Promise.resolve(false);
  nodes.confirmTitle.textContent = title;
  nodes.confirmMessage.textContent = message;
  nodes.confirmOkBtn.textContent = confirmLabel;
  nodes.confirmOkBtn.classList.toggle("danger", danger);
  nodes.confirmOkBtn.classList.toggle("primary", !danger);
  nodes.confirmDialog.showModal();
  nodes.confirmOkBtn.focus();
  return new Promise((resolve) => {
    state.confirmResolve = resolve;
  });
}

function resolveConfirm(value) {
  const resolve = state.confirmResolve;
  state.confirmResolve = null;
  if (nodes.confirmDialog.open) nodes.confirmDialog.close();
  if (resolve) resolve(value);
}

function askText({ title, label, value = "", submitLabel = "OK" }) {
  nodes.textTitle.textContent = title;
  nodes.textLabel.textContent = label;
  nodes.textInput.value = value;
  nodes.textSubmitBtn.textContent = submitLabel;
  nodes.textDialog.showModal();
  nodes.textInput.focus();
  nodes.textInput.select();
  return new Promise((resolve) => {
    state.textDialogResolve = resolve;
  });
}

function resolveTextDialog(value) {
  const resolve = state.textDialogResolve;
  state.textDialogResolve = null;
  if (nodes.textDialog.open) nodes.textDialog.close();
  resolve?.(value);
}

async function makeFolder() {
  if (state.current.side === "home") return;
  const name = await askText({ title: "新規フォルダ", label: "フォルダ名", submitLabel: "作成" });
  if (!name) return;
  try {
    await api("/api/mkdir", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ side: state.current.side, sessionId: state.sessionId, path: state.current.path, name })
    });
    await loadPane(state.current.path, { side: state.current.side, title: state.current.title });
  } catch (error) {
    toast(error.message, true);
  }
}

async function performRename(entry, nextName) {
  if (!nextName || nextName === entry.name) return;
  if (nextName === "." || nextName === ".." || /[\\/\x00-\x1f]/.test(nextName) || nextName.includes(":")) {
    toast("1つの有効な名前を入力してください", true);
    return;
  }
  const sep = state.current.side === "remote" || !entry.path.includes("\\") ? "/" : "\\";
  const parent = entry.path.split(/[\\/]/).slice(0, -1).join(sep) || (state.current.side === "remote" ? "/" : "");
  const to = parent === "/" ? `/${nextName}` : `${parent}${sep}${nextName}`;
  try {
    await api("/api/rename", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ side: state.current.side, sessionId: state.sessionId, from: entry.path, to })
    });
    await loadPane(state.current.path, { side: state.current.side, title: state.current.title });
  } catch (error) {
    toast(error.message, true);
  }
}

// F2 / context menu: rename in place (Explorer-style). Falls back to the text
// dialog when the row isn't rendered (e.g. filtered out).
function renameEntry(entry) {
  const row = nodes.fileRows.querySelector(`[data-key="${CSS.escape(entryKey(entry))}"]`);
  const nameEl = row?.querySelector(".name");
  if (!nameEl || row.querySelector(".inline-rename")) {
    askText({ title: "名前を変更", label: "新しい名前", value: entry.name, submitLabel: "変更" })
      .then((nextName) => performRename(entry, nextName));
    return;
  }
  const input = document.createElement("input");
  input.className = "inline-rename";
  input.value = entry.name;
  nameEl.replaceChildren(input);
  let settled = false;
  const finish = (commit) => {
    if (settled) return;
    settled = true;
    const value = input.value.trim();
    nameEl.textContent = entry.name;
    if (commit && value && value !== entry.name) void performRename(entry, value);
  };
  for (const type of ["click", "dblclick", "contextmenu"]) {
    input.addEventListener(type, (event) => event.stopPropagation());
  }
  input.addEventListener("keydown", (event) => {
    event.stopPropagation();
    if (event.key === "Enter") { event.preventDefault(); finish(true); }
    else if (event.key === "Escape") { event.preventDefault(); finish(false); }
  });
  input.addEventListener("blur", () => finish(true));
  input.focus();
  const dot = entry.type === "file" ? entry.name.lastIndexOf(".") : -1;
  input.setSelectionRange(0, dot > 0 ? dot : entry.name.length);
}

async function restoreDeleted(anchor) {
  const folder=state.current, sessionId=state.sessionId;
  const current=()=>state.current===folder && sessionId===state.sessionId;
  const request=extra=>api("/api/remote/trash",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({sessionId,parent:folder.path,...extra})});
  try {
    const {entries}=await request({});
    if (!current()) return;
    if (!entries.length) return toast("この場所で復元できる項目はありません。");
    showActions("元の場所に復元",entries.map(({name,id,date})=>[
      name+"　"+new Date(date).toLocaleString("ja-JP"),async()=>{
        if (!await askConfirm({message:name+" を "+folder.path+" に戻しますか？",confirmLabel:"復元"}) || !current()) return;
        try {
          await request({id,name});
          if (current()) await loadPane(folder.path,{side:"remote",title:folder.title});
          toast(name+" を復元しました");
        } catch(error) {toast(error.message,true);}
      }
    ]),anchor);
  } catch(error) {toast(error.message,true);}
}

function deleteEntry(entry) {return deleteItems([entry]);}
function deleteSelected() {return deleteItems(selectedEntries());}
async function deleteItems(items) {
  if (!items.length) return;
  const folder=state.current, sessionId=state.sessionId;
  const current=()=>state.current===folder && sessionId===state.sessionId;
  const remote=folder.side==="remote";
  const label=items.length===1?items[0].name:items.length+"件の項目";
  const message=remote?label+" を同じ場所の「FILNIO Trash」に移しますか？\n操作メニューから復元できます。サーバーの空き容量は増えません。"
    : label+" をゴミ箱に移しますか？";
  if (!await askConfirm({message,confirmLabel:"ゴミ箱に移す",danger:true}) || !current()) return;
  let moved=0;
  try {
    for (const entry of items) {
      if (!current()) break;
      await api("/api/delete",{method:"POST",headers:{"Content-Type":"application/json"},
        body:JSON.stringify({side:folder.side,sessionId,path:entry.path,type:entry.type})});
      moved++;
    }
  } catch(error) {toast((moved?moved+"件移動済み。":"")+error.message,true);}
  finally {
    if (moved && current()) {
      clearSelection(false);
      await loadPane(folder.path,{side:folder.side,title:folder.title});
    }
  }
}

async function pasteClipboard() {
  if (!state.clipboard.items.length) return;
  if (!currentSideCanPaste()) {
    toast("この場所には貼り付けできません", true);
    return;
  }
  if (panes.passPaste()) return;
  const clipSide = state.clipboard.items[0].side;
  if (clipSide === "remote" && state.clipboard.sessionId !== state.sessionId) {
    toast("転送元に接続し直してファイルを選択してください", true);
    return;
  }
  const tray = state.clipboard;
  if (tray.busy) return;
  tray.busy = true;
  const {side, path: destination, title} = state.current;
  const sessionId = state.sessionId;
  try {
    if (clipSide !== side) {
      await pasteAcrossSides(clipSide);
      return;
    }
    if (side==="local") {
      const move = tray.mode==="move";
      const plan = await prepareLocal(api,tray.items,destination,move);
      if (state.clipboard!==tray || side!==state.current.side || destination!==state.current.path) return;
      if (!plan?.length) return;
      await enqueueLocal(api,plan,destination,move);
      const accepted = new Set(plan.map(item=>item.path));
      tray.items = tray.items.filter(item=>!accepted.has(item.path));
      return;
    }
    const reservedNames = new Set(state.current.entries.map((entry) => entry.name));
    const endpoint = tray.mode === "move" ? "/api/move" : "/api/copy";
    const batch = [...tray.items];
    for (const item of batch) {
      const target = joinTargetPath(destination, uniquePasteName(item.name, reservedNames));
      await api(endpoint, {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ side, sessionId, from: item.path, to: target, type: item.type })
      });
      tray.items.shift();
    }
    toast(`${batch.length}件の${tray.mode === "move" ? "移動" : "コピー"}が完了しました`);
  } catch (error) {
    toast(`${tray.items[0]?.name || ""} · ${error.message}`, true);
  } finally {
    tray.busy = false;
    if (state.clipboard === tray && !tray.items.length) clearClipboard();
    if (side !== "local" && side === state.current.side && destination === state.current.path && sessionId === state.sessionId && !state.openingFolder) {
      await loadPane(destination, {side, title, skipHistory: true});
    }
  }
}

async function copyText(value, label = "パス") {
  try {
    await navigator.clipboard.writeText(value);
    toast(label + "をコピーしました");
  } catch { toast("クリップボードにコピーできませんでした。", true); }
}

function copySelectedPaths() {
  const text = selectedEntries().map((entry) => entry.path).join("\n");
  return copyText(text);
}

function copySelectedNames() {
  const text = selectedEntries().map((entry) => entry.name).join("\n");
  return copyText(text, "名前");
}

function infoRow(label, value) {
  const row = document.createElement("div");
  row.className = "info-row";
  const key = document.createElement("span");
  key.textContent = label;
  const val = document.createElement("strong");
  val.textContent = value || "-";
  row.append(key, val);
  return row;
}

function showInfoSheet(items) {
  if (!items.length) return;
  const folders = items.filter((entry) => entry.type === "directory").length;
  const total = fileSizeTotal(items);
  state.infoCopyText = items.map((entry) => entry.path).join("\n");
  nodes.infoTitle.textContent = items.length === 1 ? items[0].name : `${items.length}件の情報`;
  nodes.infoBody.replaceChildren();

  if (items.length === 1) {
    const [entry] = items;
    nodes.infoBody.append(
      infoRow("名前", entry.name),
      infoRow("種類", kindFor(entry)),
      infoRow("サイズ", entry.type === "directory" ? "—" : formatBytes(entry.size)),
      infoRow("更新日時", formatDate(entry.modifiedAt)),
      ...["added","created","accessed"].filter(k=>entry[k+"At"]).map(k=>infoRow(dateLabels[k],formatDate(entry[k+"At"]))),
      ...(storageDescription(entry) ? [infoRow("保存状態", storageDescription(entry))] : []),
      infoRow("場所", entry.path),
      infoRow("権限", entry.permissions || "-")
    );
  } else {
    nodes.infoBody.append(
      infoRow("項目", `${items.length}件`),
      infoRow("フォルダ", `${folders}件`),
      infoRow("ファイル", `${items.length - folders}件`),
      infoRow("サイズ", total || "—"),
      infoRow("場所", state.current.path)
    );
    const list = document.createElement("div");
    list.className = "info-path-list";
    for (const entry of items.slice(0, 12)) {
      const item = document.createElement("span");
      item.textContent = entry.path;
      list.append(item);
    }
    if (items.length > 12) {
      const more = document.createElement("span");
      more.textContent = `ほか ${items.length - 12}件`;
      list.append(more);
    }
    nodes.infoBody.append(list);
  }
  nodes.infoDialog.showModal();
}

// LifeOS配布サーバーと ssh config のホストは資格情報を持たない。
// 以前はクリックしても「パスワードが必要です」で失敗するだけで、保存する導線が
// 接続ダイアログを手で全部埋める以外に無かった。ここでは同じダイアログを
// 配布値で埋めて開き、入力後に serverMergeKey が一致する形で保存する。
let credentialTarget = null;

function needsCredentials(server) {
  return !server.hasPassword && !server.hasPrivateKey;
}

function fillConnectForm(values) {
  const form = nodes.connectForm;
  for (const [key, value] of Object.entries(values)) {
    const field = form.elements[key];
    if (field) field.value = value == null ? "" : String(value);
  }
  syncProtocolFields();
}

function resetConnectDialog() {
  credentialTarget = null;
  nodes.connectDialogTitle.textContent = "リモート接続";
  $("#connectStatus").hidden = true;
  nodes.connectNote.hidden = true;
  nodes.connectNote.textContent = "";
  nodes.connectNote.classList.remove("credential-note");
  nodes.rememberCredentialsToggle.checked = !nodes.rememberCredentialsToggle.disabled;
  // 入力済みのパスワード/秘密鍵をダイアログに残さない
  for (const key of ["password", "privateKey"]) {
    const field = nodes.connectForm.elements[key];
    if (field) field.value = "";
  }
}

/** 配布サーバー/ssh configホストの資格情報を尋ねる。target は保存時のid引き継ぎに使う。 */
function openCredentialPrompt(target, note) {
  $("#connectStatus").hidden = true;
  credentialTarget = target;
  fillConnectForm({
    name: target.name || "",
    protocol: target.protocol || "sftp",
    port: target.port || (target.protocol === "sftp" || !target.protocol ? 22 : 21),
    host: target.host || "",
    username: target.username || "",
    initialPath: target.initialPath || "/",
    password: "",
    privateKey: ""
  });
  nodes.connectDialogTitle.textContent = "資格情報の入力";
  nodes.connectNote.textContent = note;
  nodes.connectNote.hidden = false;
  nodes.connectNote.classList.add("credential-note");
  nodes.rememberCredentialsToggle.checked = !nodes.rememberCredentialsToggle.disabled;
  nodes.connectDialog.showModal();
  const password = nodes.connectForm.elements.password;
  if (password) password.focus();
}

/**
 * 入力された資格情報をローカルに保存する。
 * protocol/name/username/initialPath を配布値と同一で送ることが要点。
 * サーバー側の serverMergeKey がこの4つで一致判定するので、ずれると
 * 次回も「パスワードが必要」に戻ってしまう。
 */
async function saveCredentialsForTarget(body, target) {
  const record = {
    ...body,
    id: target?.id || undefined,
    protocol: target?.protocol || body.protocol,
    name: target?.name || body.name,
    username: target?.username || body.username,
    initialPath: target?.initialPath || body.initialPath || "/"
  };
  await api("/api/servers", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(record)
  });
  const payload = await api("/api/servers");
  state.servers = payload.servers || [];
  renderServers();
}

/** 保存済みサーバー行のクリック。資格情報が無ければ失敗させず入力を促す。 */
async function connectToSavedServer(server) {
  if (needsCredentials(server)) {
    openCredentialPrompt(server, server.source === "lifeos"
      ? "LifeOSから配布された接続先です。パスワード（またはSFTPの秘密鍵）はこの端末に保存されていないため、初回だけ入力してください。"
      : "この接続先にはパスワードが保存されていません。入力してください。");
    return;
  }
  const ok = await connectWithBody({ serverId: server.id }, server.name);
  if (ok === false) {
    openCredentialPrompt(server, "接続できませんでした。保存済みの資格情報が古い可能性があります。入力し直してください。");
  }
}

/** ssh config のホスト。IdentityFileがあればそのまま繋がるので、失敗時だけ促す。 */
async function connectToSshHost(host) {
  const ok = await connectWithBody({ configHost: host.alias }, host.alias);
  if (ok !== false) return;
  openCredentialPrompt({
    name: host.alias,
    configHost: host.alias,
    protocol: "sftp",
    host: host.host,
    port: host.port || 22,
    username: host.username || "",
    initialPath: "/"
  }, "~/.ssh/config のホストです。鍵で入れなかったので、パスワードか秘密鍵を入力してください。");
}

async function connectVerified(body) {
  const connect = (request) => api("/api/connect", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(request)
  });
  try {
    return await connect(body);
  } catch (error) {
    if (!error.challenge) throw error;
    const { host, port, endpoint, fingerprint } = error.challenge;
    const confirmed = await askConfirm({
      title: "SFTPサーバーの本人確認",
      message: host + ":" + port + "\n" + fingerprint + "\n管理者から受け取った指紋と一致しますか？",
      confirmLabel: "一致する・保存して接続"
    });
    if (!confirmed) throw new Error("ホスト鍵の確認を取り消しました。");
    return connect({ ...body, approvedKey: { endpoint, fingerprint } });
  }
}

let pendingConnection = null;
let failedConnection = "";
let sessionUncertain = false;
function connectionKey(target) {
  if (target?.serverId) return "server/" + target.serverId;
  if (target?.configHost) return "ssh/" + target.configHost;
  return "";
}
function renderConnectionState() {
  const current = connectionKey(state.remoteConnection);
  const pending = connectionKey(pendingConnection);
  const summary = state.sessionId ? (sessionUncertain ? "状態未確認" : "接続済み") + " · " + state.remoteLabel
    : pendingConnection ? "接続中…" : "サーバー未接続";
  nodes.appState.textContent = nodes.appState.title = summary;
  nodes.disconnectBtn.disabled = !state.sessionId;
  for (const button of document.querySelectorAll("#serverList .side-item, #sshList .side-item")) {
    const key = button.dataset.connection;
    const connected = Boolean(key && key === current && state.sessionId);
    const selected = button.dataset.path
      ? state.current.side === "local" && button.dataset.path === state.current.path
      : state.current.side === "remote" && connected;
    button.classList.toggle("active", selected);
    if (!key) continue;
    const status = connected ? (sessionUncertain ? "未確認" : "接続済み") :
      key === pending ? "接続中…" : key === failedConnection ? "接続失敗" : "未接続";
    button.dataset.status = status;
    button.querySelector(".connection-state").textContent = status;
  }
}

function clearConnection() {
  state.sessionId = "";
  state.remoteLabel = "";
  state.remoteConnection = null;
  sessionUncertain = false;
  if (state.current.side === "remote") setHome({skipHistory:true});
  else renderConnectionState();
}
async function checkConnection() {
  const id = state.sessionId;
  if (!id || document.hidden) return;
  try {
    const {connected} = await sessionRequest("session/status",id);
    if (id !== state.sessionId) return;
    if (!connected) {
      clearConnection();
      toast("サーバーとの接続が切れました",true);
      return;
    }
    if (!sessionUncertain) return;
    sessionUncertain = false;
  } catch {
    if (id !== state.sessionId) return;
    sessionUncertain = true;
  }
  renderConnectionState();
}
setInterval(checkConnection,5000);
window.addEventListener("focus",checkConnection);
function sessionRequest(action,sessionId) {
  return api("/api/"+action,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({sessionId})});
}
function openServer(target,connect) {
  if (state.sessionId && connectionKey(target) === connectionKey(state.remoteConnection)) {
    return loadPane(state.remoteConnection.cwd,{side:"remote",title:state.remoteLabel});
  }
  return connect();
}
async function connectWithBody(body, title = "", target = body) {
  if (pendingConnection) { toast("接続処理中です"); return null; }
  if (state.sessionId && [...state.transfers.values()].some(job => job.direction!=="local" && ["queued","running"].includes(job.status))) {
    toast("転送が終わってから接続を切り替えてください"); return null;
  }
  pendingConnection = target;
  failedConnection = "";
  renderConnectionState();
  const previous = state.sessionId;
  try {
    toast("接続中...");
    const payload = await connectVerified(body);
    if (previous && previous === state.sessionId) {
      void sessionRequest("disconnect",previous).catch(()=>{});
      if (state.current.side === "remote") setHome({skipHistory:true});
    }
    sessionUncertain = false;
    state.sessionId = payload.sessionId;
    state.remoteLabel = title || body.name || payload.label;
    state.remoteConnection = {
      serverId: target.serverId || "",
      configHost: target.configHost || "",
      cwd: payload.cwd || "/",
      name: title || body.name || payload.label
    };
    nodes.connectDialog.close();
    await loadPane(payload.cwd || "/", { side: "remote", title: state.remoteLabel });
    toast("接続しました");
    return true;
  } catch (error) {
    failedConnection = connectionKey(target);
    toast(error.message, true);
    return false;
  } finally {
    pendingConnection = null;
    renderConnectionState();
  }
}

async function disconnect() {
  const id = state.sessionId;
  if (!id) return;
  try {
    await sessionRequest("disconnect",id);
    if (id !== state.sessionId) return;
    clearConnection();
    toast("切断しました");
  } catch { await checkConnection(); }
}

function setViewMode(mode) {
  state.viewMode = mode;
  localStorage.setItem("filnio.viewMode", mode);
  views.saveMode(mode);
  updateChrome();
  renderRows();
}

// Explorer-style defaults: name/kind ascending, size/modified descending.
const SORT_DEFAULT_DIR = { name: "asc", kind: "asc", size: "desc", modified: "desc", added: "desc", created: "desc", accessed: "desc" };

function setSort(sort, dir) {
  state.sort = sort;
  state.sortDir = dir || SORT_DEFAULT_DIR[sort] || "asc";
  if (state.current.side === "local" && state.current.path) {
    void saveSizes({folderSort:{path:state.current.path,key:state.sort,dir:state.sortDir}});
  }
  renderSortHeader();
  renderRows();
}

function toggleSortColumn(column) {
  if (effectiveSort() === column) {
    setSort(column, state.sortDir === "asc" ? "desc" : "asc");
  } else {
    setSort(column);
  }
}

function renderSortHeader() {
  const sort = effectiveSort();
  const date = nodes.listHead.querySelector("[data-date-column]");
  date.dataset.sort = dateLabels[sort] ? sort : "modified";
  date.firstChild.nodeValue = dateLabels[date.dataset.sort];
  nodes.listHead.querySelectorAll(".head-cell").forEach((cell) => {
    const active = cell.dataset.sort === sort;
    cell.setAttribute("aria-label",cell.firstChild.nodeValue + (active ? (state.sortDir === "desc" ? " 降順" : " 昇順") : ""));
    cell.classList.toggle("active", active);
    cell.querySelector(".sort-arrow").textContent = active
      ? (state.sortDir === "desc" ? "arrow_downward" : "arrow_upward")
      : "";
  });
}

function sideButton({ iconName, label, detail, onClick, className = "", dataset = {} }) {
  const button = document.createElement("button");
  button.type = "button";
  button.className = `side-item ${className}`.trim();
  button.title = detail ? label + "\n" + detail : label;
  button.append(icon(iconName));
  const text = document.createElement("span");
  text.innerHTML = `<strong></strong><small></small>`;
  text.querySelector("strong").textContent = label;
  text.querySelector("small").textContent = detail || "";
  if (dataset.connection) {
    const badge = document.createElement("span");
    badge.className = "connection-state";
    text.append(badge);
  }
  button.append(text);
  for (const [key, value] of Object.entries(dataset)) button.dataset[key] = value;
  button.addEventListener("click", onClick);
  // Sidebar folders accept in-app drops (local side only).
  if (dataset.side === "local" && dataset.path) {
    button.addEventListener("dragover", (event) => {
      if (!state.dragItems?.length || (state.current.side === "local" && !internalDropAllowed(dataset.path))) return;
      event.preventDefault();
      event.dataTransfer.dropEffect = state.current.side==="remote" || copyDrop(event) ? "copy" : "move";
      button.classList.add("drop-target");
    });
    button.addEventListener("dragleave", event => { if (!button.contains(event.relatedTarget)) button.classList.remove("drop-target"); });
    button.addEventListener("drop", (event) => {
      if (!state.dragItems?.length || (state.current.side === "local" && !internalDropAllowed(dataset.path))) return;
      event.preventDefault();
      event.stopPropagation();
      button.classList.remove("drop-target");
      if (state.current.side === "remote") {
        const items = state.dragItems; state.dragItems=null;
        void startTransfer({direction:"download",items,destinationDir:dataset.path,label:"ダウンロード ("+items.length+")"});
      } else void dropDragItemsInto(dataset.path, copyDrop(event));
    });
  }
  return button;
}

function renderLocations() {
  const networkLocations = state.locations.filter((location) => location.network);
  const normalLocations = state.locations.filter((location) => !location.network);
  nodes.locationList.replaceChildren(...normalLocations.map((location) => sideButton({
    iconName: location.icon || "folder",
    label: location.label,
    detail: location.path,
    dataset: { side: "local", path: location.path },
    onClick: () => openLocation(location)
  })));
  const networkButtons = networkLocations.map((location) => sideButton({
    iconName: location.icon || "dns",
    label: location.label,
    detail: location.path,
    dataset: { side: "local", path: location.path },
    onClick: () => openLocation(location)
  }));
  nodes.serverList.replaceChildren(...networkButtons);
}

function renderServers() {
  const savedRemoteButtons = state.servers.map((server) => sideButton({
    iconName: server.protocol === "ftp" || server.protocol === "ftps" ? "cloud_sync" : "dns",
    label: server.name,
    detail: `${server.source === "lifeos" ? "LifeOS / " : ""}${String(server.protocol || "sftp").toUpperCase()} ${server.username}@${server.host}:${server.port}`,
    dataset: { connection: connectionKey({serverId:server.id}) },
    onClick: () => openServer({serverId:server.id},()=>connectToSavedServer(server))
  }));
  nodes.serverList.querySelectorAll("[data-connection]").forEach(row=>row.remove());
  nodes.serverList.append(...savedRemoteButtons);
  $(".ssh-heading").hidden = !state.sshHosts.length;
  nodes.sshList.replaceChildren(...state.sshHosts.map((host) => sideButton({
    iconName: "terminal",
    label: host.alias,
    detail: `${host.username || "user"}@${host.host}:${host.port || 22}`,
    dataset: { connection:connectionKey({configHost:host.alias}) },
    onClick: () => openServer({configHost:host.alias},()=>connectToSshHost(host))
  })));
  renderConnectionState();
}

function syncProtocolFields() {
  const protocol = nodes.protocolSelect.value;
  if (!nodes.portInput.value || ["21", "22"].includes(nodes.portInput.value)) {
    nodes.portInput.value = protocol === "sftp" ? "22" : "21";
  }
  nodes.privateKeyLabel.classList.toggle("hidden", protocol !== "sftp");
}

async function loadBootstrap() {
  const [locations, sshHosts, servers, recent, places] = await Promise.all([
    api("/api/locations"),
    api("/api/ssh-config").catch(() => ({ hosts: [] })),
    api("/api/servers").catch(() => ({ servers: [] })),
    api("/api/local/recent").catch(() => ({ entries: [] })),
    api("/api/recent-places").catch(() => [])
  ]);
  state.locations = locations.locations || [];
  state.sshHosts = sshHosts.hosts || [];
  state.servers = servers.servers || [];
  state.recentFiles = recent.entries || [];
  if (places.length) state.recentPlaces = places;
  renderLocations();
  renderServers();
  setHome({ skipHistory: true });
}

function wire() {
  $("#homeBtn").addEventListener("click", setHome);
  $("#homeBtn").addEventListener("click", closeSidebarOnNarrow);
  $("#homeConnectBtn").addEventListener("click", () => { resetConnectDialog(); nodes.connectDialog.showModal(); });
  $("#networkPlaceBtn").addEventListener("click", addNetworkPlace);
  $("#sidebarToggle").addEventListener("click", () => {
    setSidebar(nodes.app.dataset.sidebar !== "open");
  });
  $("#sidebarCloseBtn").addEventListener("click", () => setSidebar(false));
  $("#sidebarScrim").addEventListener("click", () => setSidebar(false));
  // Context menu: empty-area right-click + keyboard navigation.
  nodes.fileRows.addEventListener("contextmenu", (event) => {
    if (event.target.closest(".file-entry")) return;
    if (state.current.side === "home") return;
    event.preventDefault();
    showFolderActions(event);
  });
  nodes.fileRows.addEventListener("click",event=>{ if (!event.target.closest(".file-entry")) clearSelection(); });
  nodes.contextMenu.addEventListener("keydown", (event) => {
    const buttons = [...nodes.contextMenu.querySelectorAll("button")];
    const index = buttons.indexOf(document.activeElement);
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      const delta = event.key === "ArrowDown" ? 1 : -1;
      buttons[(index + delta + buttons.length) % buttons.length]?.focus();
    } else if (event.key === "Escape") {
      event.preventDefault();
      event.stopPropagation();
      closeContextMenu();
    }
  });
  nodes.infoCloseBtn.addEventListener("click", () => nodes.infoDialog.close());
  bindDialogBackdropClose(nodes.infoDialog);
  nodes.infoCopyPathBtn.addEventListener("click", () => {
    void copyText(state.infoCopyText);
  });
  nodes.textForm.addEventListener("submit", (event) => {
    event.preventDefault();
    resolveTextDialog(nodes.textInput.value.trim());
  });
  nodes.textCloseBtn.addEventListener("click", () => resolveTextDialog(""));
  nodes.textCancelBtn.addEventListener("click", () => resolveTextDialog(""));
  nodes.textDialog.addEventListener("cancel", () => resolveTextDialog(""));
  nodes.backBtn.addEventListener("click", () => navigateSnapshot(state.nav.back.pop(), "back"));
  nodes.navForwardBtn.addEventListener("click", () => navigateSnapshot(state.nav.forward.pop(), "forward"));
  $("#refreshBtn").addEventListener("click", () => state.current.side === "home" ? loadBootstrap() : loadPane(state.current.path, { refresh:true, side: state.current.side, title: state.current.title }));
  $("#recentRefreshBtn").addEventListener("click", loadBootstrap);
  $("#viewToggleBtn").addEventListener("click", () => setViewMode(state.viewMode === "grid" ? "list" : "grid"));
  nodes.fileRows.addEventListener("scroll", loadVisibleMedia, { passive: true });
  $("#moreBtn").addEventListener("click", showMainActions);
  nodes.transferTrayToggle.addEventListener("click", () => {
    state.transferTrayCollapsed = !state.transferTrayCollapsed;
    renderTransfers();
  });
  nodes.transferClearBtn.addEventListener("click", clearFinishedTransfers);
  nodes.settingsUrlInput.addEventListener("input", () => { nodes.settingsTokenInput.value = ""; });
  nodes.settingsDialog.addEventListener("close", () => { nodes.settingsTokenInput.value = ""; });
  nodes.settingsForm.addEventListener("submit", (event) => {
    event.preventDefault();
    saveSettings();
  });
  nodes.settingsCloseBtn.addEventListener("click", () => nodes.settingsDialog.close());
  nodes.settingsCancelBtn.addEventListener("click", () => nodes.settingsDialog.close());
  bindDialogBackdropClose(nodes.settingsDialog);
  nodes.confirmOkBtn.addEventListener("click", () => resolveConfirm(true));
  nodes.confirmCancelBtn.addEventListener("click", () => resolveConfirm(false));
  nodes.confirmDialog.addEventListener("cancel", (event) => { event.preventDefault(); resolveConfirm(false); });
  nodes.listHead.querySelectorAll(".head-cell").forEach((cell) => {
    cell.addEventListener("click", () => toggleSortColumn(cell.dataset.sort));
  });
  nodes.listHead.querySelector("[data-date-column]").addEventListener("contextmenu",event=>{
    event.preventDefault();
    $("#appearancePanel").showPopover();
    $("#folderSort").focus();
  });
  renderSortHeader();
  $("#helpCloseBtn").addEventListener("click", () => nodes.helpDialog.close());
  bindDialogBackdropClose(nodes.helpDialog);
  $("#newConnectionBtn").addEventListener("click", () => {
    resetConnectDialog();
    nodes.connectDialog.showModal();
  });
  nodes.protocolSelect.addEventListener("change", syncProtocolFields);
  nodes.connectDialog.addEventListener("close", () => {
    resetConnectDialog();
    syncProtocolFields();
  });
  $("#closeDialogBtn").addEventListener("click", () => nodes.connectDialog.close());
  $("#editPath").addEventListener("click",editPath);
  function submitPath() {
    const path=nodes.pathInput.value;
    $("#pathbar").classList.remove("editing-path");
    loadPane(path,{side:state.current.side==="home"?"local":state.current.side});
  }
  $("#goBtn").addEventListener("click",submitPath);
  nodes.pathInput.addEventListener("keydown", event=>{
    if (event.key==="Enter") submitPath();
    if (event.key==="Escape") {$("#pathbar").classList.remove("editing-path"); $("#editPath").focus();}
  });
  async function replayMove(action) {
    try {
      await api("/api/local/move-history",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({action})});
      $("#refreshBtn").click();
      void panes.peerRefresh();
    } catch(error) { toast(error.message,true); }
  }
  const searchCommands = () => ({
    ...(tabs.length>1 ? {
      "現在のタブを閉じる":closeFolderTab,
      "次のタブ":()=>switchTab((activeTab+1)%tabs.length),
      "前のタブ":()=>switchTab((activeTab+tabs.length-1)%tabs.length)
    } : {}),
    ...(state.current.side==="local" ? {
      "移動・名前変更を取り消す":()=>replayMove("undo"),
      "移動・名前変更をやり直す":()=>replayMove("redo")
    } : {}),
    "名前変更": () => renameSelection(selectedEntries()),
    "転送履歴": () => { state.transferTrayCollapsed = false; renderTransfers(); if (!state.transfers.size) toast("転送履歴はありません"); },
    "分割表示": panes.toggleSplit
  });
  organizer.bindCommands(searchCommands);
  for (const input of [nodes.searchInput, nodes.homeSearchInput]) {
    input.addEventListener("input", () => {
      if (input.value.startsWith(">") && !input.matches(":disabled")) {
        const filter = input.value.slice(1);
        input.value = state.query;
        organizer.palette(filter);
        return;
      }
      input.removeAttribute("list");
      state.query = input.value;
      nodes.searchInput.value = state.query;
      nodes.homeSearchInput.value = state.query;
      syncFileCommands();
      if (state.current.side !== "home") renderRows();
      else renderHome();
    });
    input.addEventListener("keydown", event => {
      if (event.key === "Escape") {
        resetSearch();
        if (state.current.side === "home") renderHome(); else renderRows();
      }
    });
  }
  $("#searchClearBtn").addEventListener("click", () => {
    state.query = "";
    nodes.searchInput.value = nodes.homeSearchInput.value = "";
    renderRows(); nodes.searchInput.focus();
  });
  $("#resetFiltersBtn").addEventListener("click", () => { resetSearch(); renderRows(); });
  $("#typeFilter").addEventListener("change", event => { state.typeFilter = event.target.value; clearSelection(false); renderRows(); });
  $("#folderSort").addEventListener("change",event=>{
    const [key,dir]=event.target.value.split("-");
    setSort(key,dir);
  });
  nodes.connectForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const body = Object.fromEntries(new FormData(nodes.connectForm).entries());
    const target = credentialTarget;
    const same = target && body.host === target.host && body.protocol === (target.protocol || "sftp")
      && Number(body.port) === Number(target.port || (body.protocol === "sftp" ? 22 : 21))
      && body.username === target.username;
    const ok = await connectWithBody(body, "",same ? {serverId:target.id,configHost:target.configHost} : {});
    if (!ok) return;
    // 繋がってから保存する。誤ったパスワードを保存して次回も失敗する、を避ける。
    if (nodes.rememberCredentialsToggle.checked && (body.password || body.privateKey)) {
      try {
        await saveCredentialsForTarget(body, target);
        toast("接続しました（資格情報を保存）");
      } catch (error) {
        toast("接続しましたが保存に失敗: " + error.message, true);
      }
    }
  });
  $("#saveServerBtn").addEventListener("click", async () => {
    try {
      await api("/api/servers", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(Object.fromEntries(new FormData(nodes.connectForm).entries()))
      });
      const payload = await api("/api/servers");
      state.servers = payload.servers || [];
      renderServers();
      toast("保存しました");
    } catch (error) {
      toast(error.message, true);
    }
  });
  $("#testConnectBtn").addEventListener("click", async () => {
    const button = $("#testConnectBtn");
    button.disabled = true;
    button.textContent = "接続中…";
    const status = $("#connectStatus");
    status.hidden = false;
    status.textContent = "接続中…";
    status.classList.remove("error");
    try {
    const body = Object.fromEntries(new FormData(nodes.connectForm).entries());
    const payload = await connectVerified(body);
    await api("/api/disconnect", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ sessionId: payload.sessionId })
    }).catch(() => {});
    status.textContent = "接続できます";
    } catch (error) {
      status.textContent = `接続できません: ${error.message}`;
      status.classList.add("error");
    } finally {
      button.disabled = false;
      button.textContent = "テスト";
    }
  });
  nodes.disconnectBtn.addEventListener("click", disconnect);
  $("#quickPrev").onclick=()=>stepQuickLook(-1);
  $("#quickNext").onclick=()=>stepQuickLook(1);
  $("#viewerBackBtn").addEventListener("click", () => closeViewer(false));
  $("#viewerCloseBtn").addEventListener("click", () => closeViewer(true));
  nodes.playPauseBtn.addEventListener("click", togglePlay);
  nodes.miniPlayBtn.addEventListener("click", togglePlay);
  $("#miniOpenBtn").addEventListener("click", () => {
    if (!state.media.entry) return;
    state.media.minimized = false;
    nodes.viewer.classList.remove("hidden");
    syncMediaUi();
  });
  $("#miniCloseBtn").addEventListener("click", () => closeViewer(true));
  $("#prevMediaBtn").addEventListener("click", () => nextMedia(-1));
  $("#nextMediaBtn").addEventListener("click", () => nextMedia(1));
  $("#rewindBtn").addEventListener("click", () => seekBy(-10));
  $("#forwardBtn").addEventListener("click", () => seekBy(10));
  nodes.mediaSeek.addEventListener("input", () => {
    if (!state.media.element?.duration) return;
    state.media.element.currentTime = (Number(nodes.mediaSeek.value) / 1000) * state.media.element.duration;
  });
  nodes.speedSelect.addEventListener("change", () => {
    state.media.speed = Number(nodes.speedSelect.value);
    applySpeed();
  });
  nodes.repeatBtn.addEventListener("click", cycleRepeat);
  nodes.queueToggleBtn.addEventListener("click", () => {
    state.media.queueOpen = !state.media.queueOpen;
    localStorage.setItem("filnio.queueOpen", state.media.queueOpen ? "1" : "0");
    syncMediaUi();
    renderMediaQueue();
  });
  for (const [id,reset] of [["#chooseArchiveTool",false],["#resetArchiveTool",true]]) {
    $(id).addEventListener("click",async () => {
      try {
        const tool=await api("/api/archive/tool",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({reset})});
        $("#archiveToolState").textContent="解凍エンジン　" + tool.path;
      } catch(error) { toast(error.message,true); }
    });
  }
  $("#installMediaAddon").addEventListener("click", async event => {
    const button = event.currentTarget;
    button.disabled = true;
    nodes.settingsMediaState.textContent = "FFmpegの追加を待っています…";
    try {
      await api("/api/media/install", {method:"POST"});
      await openSettingsDialog();
    } catch (error) { nodes.settingsMediaState.textContent = error.message; }
    finally { button.disabled = false; }
  });
  window.addEventListener("keydown", (event) => {
    if (event.defaultPrevented || event.isComposing || event.key === "Process" || document.querySelector("dialog[open]")) return;
    const target = event.target;
    const editing = target?.isContentEditable || target?.closest("input, textarea, select");
    const browsing = state.current.side !== "home" && nodes.viewer.classList.contains("hidden");
    if (!editing && nodes.viewer.classList.contains("hidden") && !nodes.contextMenu.matches(":focus-within")) {
      const mod = macKeys ? event.metaKey : event.ctrlKey;
      const key = event.key.toLowerCase();
      const fileFocus = target === document.body || target.closest("#fileRows");
      let command;
      if (mod && key==="t" && !event.shiftKey) command=newFolderTab;
      else if (mod && key==="w") command=closeFolderTab;
      else if (event.ctrlKey && key==="tab") command=()=>switchTab((activeTab+(event.shiftKey?-1:1)+tabs.length)%tabs.length);
      else if (mod && key === "f") command = () => {const input = browsing ? nodes.searchInput : nodes.homeSearchInput; input.focus(); input.select();};
      else if (browsing && state.current.side === "local" && mod && (key==="z" || (!macKeys && key==="y"))) {
        command = () => replayMove(key==="y" || event.shiftKey ? "redo" : "undo");
      }
      else if (browsing && mod && event.shiftKey && key==="c" && state.selected.size) command = copySelectedPaths;
      else if (mod && key === "," && macKeys) command = openSettingsDialog;
      else if (mod && key === "r") command = () => $("#refreshBtn").click();
      else if (mod && event.shiftKey && key === "n" && browsing) command = makeFolder;
      else if (macKeys && mod && event.shiftKey && key === "g" && browsing) command = () => {editPath();};
      else if (macKeys && mod && (event.code === "BracketLeft" || event.code === "BracketRight")) command = () => (event.code === "BracketLeft" ? nodes.backBtn : nodes.navForwardBtn).click();
      else if (browsing && ((macKeys && mod) || (!macKeys && event.altKey)) && key === "arrowup") command = () => loadPane(state.current.parent,{side:state.current.side});
      else if (browsing && mod && ["1","2","3","4"].includes(key)) command = () => setViewMode(["grid","list","columns","gallery"][Number(key)-1]);
      else if (browsing && state.selected.size && ((macKeys && mod && key === "i") || (!macKeys && event.altKey && key === "enter"))) command = () => showInfoSheet(selectedEntries());
      else if (macKeys && mod && key === "backspace" && browsing && state.selected.size) command = deleteSelected;
      else if (macKeys && mod && (key === "o" || key === "arrowdown") && browsing && state.selected.size === 1) command = () => openEntry(selectedEntries()[0]);
      else if (macKeys && mod && event.altKey && key === "v" && browsing && state.clipboard.items.length) command = async () => {
        const tray=state.clipboard;
        if (tray.busy) return;
        const previous=tray.mode;
        tray.mode="move";
        try { await pasteClipboard(); } finally { if (state.clipboard===tray) tray.mode=previous; }
      };
      else if (browsing && fileFocus && state.viewMode === "columns" && !mod && !event.altKey && !event.shiftKey &&
        ["arrowleft","arrowright"].includes(key)) command = () => views.navigateColumn(key === "arrowright");
      else if (browsing && fileFocus && !mod && !event.altKey && ["arrowup","arrowdown","arrowleft","arrowright","home","end","pageup","pagedown"].includes(key)) command = () => focusFileByKey(key,event.shiftKey);
      if (command) { event.preventDefault(); if (!event.repeat || key.startsWith("arrow") || key.startsWith("page")) command(); return; }
    }
    if (state.quickLook && !editing && !event.ctrlKey && !event.metaKey && !event.altKey && ["ArrowRight","ArrowDown","ArrowLeft","ArrowUp"].includes(event.key)) {
      event.preventDefault();
      stepQuickLook(["ArrowRight","ArrowDown"].includes(event.key)?1:-1);
      return;
    }
    if (!editing && !event.ctrlKey && !event.metaKey && !event.altKey && event.code === "Space") {
      if (state.quickLook) {
        event.preventDefault();
        if (!event.repeat) closeViewer(true);
        return;
      }
      if (browsing && state.selected.size === 1 && (target === document.body || target.closest(".file-entry"))) {
        event.preventDefault();
        if (event.repeat) return;
        const [entry] = selectedEntries();
        if (entry) showQuickLook(entry);
        return;
      }
    }
    if (!editing && event.key === "?") {
      event.preventDefault();
      if (!nodes.helpDialog.open) nodes.helpDialog.showModal();
      return;
    }
    if (!editing && browsing && !event.ctrlKey && !event.metaKey && !event.altKey &&
        event.key.length === 1 && event.key !== " " && !nodes.contextMenu.matches(":focus-within")) {
      typeaheadJump(event.key);
      return;
    }
    if (!editing && event.key === "F5") {
      event.preventDefault();
      $("#refreshBtn").click();
      return;
    }
    if (!editing && browsing && state.selected.size &&
        (event.key === "F2" || (macKeys && event.key === "Enter" && state.selected.size > 1 && target.closest("#fileRows")))) {
      event.preventDefault();
      renameSelection(selectedEntries());
      return;
    }
    if (!editing && !event.metaKey && !event.ctrlKey && event.key === "Backspace" && browsing && state.current.parent && state.current.parent !== state.current.path) {
      event.preventDefault();
      loadPane(state.current.parent, { side: state.current.side });
      return;
    }
    if (!editing && (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "l" && browsing) {
      event.preventDefault();
      editPath();
      return;
    }
    if (!editing && event.altKey && event.key === "ArrowLeft" && state.nav.back.length) {
      event.preventDefault();
      navigateSnapshot(state.nav.back.pop(), "back");
      return;
    }
    if (!editing && event.altKey && event.key === "ArrowRight" && state.nav.forward.length) {
      event.preventDefault();
      navigateSnapshot(state.nav.forward.pop(), "forward");
      return;
    }
    if (!editing && browsing && (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "a") {
      event.preventDefault();
      selectAllVisible();
      return;
    }
    if (!editing && browsing && (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "c" && state.selected.size) {
      event.preventDefault();
      setClipboard(selectedEntries(), "copy");
      return;
    }
    if (!editing && browsing && (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "x" && state.selected.size) {
      event.preventDefault();
      setClipboard(selectedEntries(), "move");
      return;
    }
    if (!editing && browsing && (event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "v" && state.clipboard.items.length) {
      event.preventDefault();
      pasteClipboard();
      return;
    }
    if (!editing && browsing && event.key === "Delete" && state.selected.size) {
      event.preventDefault();
      deleteSelected();
      return;
    }
    if (!editing && browsing && event.key === "Enter" && state.selected.size === 1 && (target === document.body || target.closest(".file-entry"))) {
      event.preventDefault();
      const [entry] = selectedEntries();
      if (entry) macKeys ? renameEntry(entry) : openEntry(entry);
      return;
    }
    if (!editing && event.key === " " && state.media.element) {
      event.preventDefault();
      togglePlay();
    }
    if (event.key === "Escape" && !nodes.viewer.classList.contains("hidden")) closeViewer(false);
    else if (event.key === "Escape" && state.selected.size) clearSelection();
    else if (event.key === "Escape") setSidebar(false);
  });
}

const views = installViews({state,nodes,api,loadPane,setViewMode,saveSizes,renderRows,updateChrome,kindFor,
  visibleEntries,selectedEntries,entryKey,openEntry,fileGlyph,icon,isImage,isVideo,mediaUrl,formatBytes,storageDescription});
const panes = installPanes({state,nodes,api,loadPane,setSidebar,selectedEntries,captureView,toast,askConfirm,
  startTransfer,joinTargetPath,uniquePasteName,updateSelectionStatus,renderPreviewPane,
  connecting:()=>Boolean(pendingConnection),sessionRequest,applyTheme});
const organizer = installOrganizer({state,nodes,api,toast,icon,renderRows,loadPane,openRecentPlace,closeSidebarOnNarrow,
  mainCommands,entryCommands,selectionCommands,selectedEntries,clipboardActions,makeFolder,closeContextMenu,
  runSearch:search=>updateDeepSearch.openSaved(search)});
const updateDeepSearch = installDeepSearch({
  organizer,
  state, nodes, fileGlyph, loadPane, resetSearch, renderRows, toggleSelection, entryKey, openEntry, toast
});
applyTheme();
window.filnioFavorites.init({ api, openFolder: path => openLocation({path, label: titleFromPath(path)}), toast, organizer });
wire();
setupPaneResizers();
void setupAppearance();
setupDragAndDrop();
setupFileGestures();
if (!panes.child) connectTransferStream();
setSidebar(window.matchMedia("(min-width: 1181px)").matches);
syncProtocolFields();
loadBootstrap().then(panes.ready).catch((error) => toast(error.message, true));

function storageDescription(entry) {
  const cloud = entry.cloud;
  if (!cloud) {
    if (!entry.providerManaged) return "";
    const availability = {online:"開くときにダウンロード",resident:"端末にダウンロード済み",keep:"オフライン用に保持する設定"};
    const sync = {error:"同期エラー",warning:"同期の警告",paused:"同期を一時停止中",excluded:"同期対象外",
      syncing:"同期中",fetching:"情報を取得中",pending:"同期保留",upload:"アップロード待ち",download:"ダウンロード待ち",
      uploaded:"アップロード済み",uploading:"アップロード中",downloading:"ダウンロード中",conflict:"同期の競合"};
    return (availability[entry.providerState] || "クラウド管理・端末の保存状態は未確認")+
      " · "+(sync[entry.providerSync] || "同期状況は提供元で確認");
  }
  const detail = cloud.error || (entry.type === "file" && Number.isFinite(cloud.cachedBytes)
    ? formatBytes(cloud.cachedBytes) + " / " + formatBytes(entry.size) : "");
  return [cloudLabel(cloud.state),detail].filter(Boolean).join(" · ");
}

function storageIndicator(entry) {
  const label = storageDescription(entry);
  if (!label) return null;
  const syncBadge = {error:"error",conflict:"conflict",warning:"error",excluded:"excluded",paused:"paused",
    pending:"pending",syncing:"busy",fetching:"busy",uploading:"syncing",downloading:"fetching",upload:"pending",download:"pending"};
  const status = entry.cloud?.state || syncBadge[entry.providerSync] || entry.providerState || "unknown";
  const badge = document.createElement("span");
  badge.className = "cloud-state";
  badge.dataset.state = status;
  badge.title = label;
  badge.setAttribute("role","img");
  badge.setAttribute("aria-label",label);
  const cloud = "M6 17a4.5 4.5 0 0 1-.7-8.94A7 7 0 0 1 18.65 9 4 4 0 0 1 18 17";
  const mark = {
    online:"M12 11v10m-4-4 4 4 4-4", partial:"M12 11v10m-4-4 4 4 4-4",
    resident:"M8 14l3 3 5-6",local:"M8 14l3 3 5-6",
    fetching:"M8 14h8m-3-3 3 3-3 3",syncing:"M12 21V11m-4 4 4-4 4 4",
    conflict:"M12 10v4m0 3v.2",error:"M12 10v4m0 3v.2",
    excluded:"M3 3l18 18",paused:"M10 11v8m4-8v8",pending:"M12 10v5l3 2",
    busy:"M8 12h8l-2-2m2 7H8l2 2",
    unknown:"M6 17h12",folder:"M6 17h12"
  };
  const d = status === "pinned" || status === "keep"
    ? "M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M8 12l3 3 5-6"
    : cloud + (mark[status] || mark.unknown);
  badge.innerHTML = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="'+d+'"/></svg>';
  return badge;
}

function cloudLabel(value) {
  return {folder:'必要時に取得',online:'オンラインのみ',partial:'一部取得済み',local:'取得済み・自動整理',pinned:'常にこの端末に保持',fetching:'保持用に取得中',syncing:'NASへ保存待ち',error:'同期を確認',unknown:'状態未確認',conflict:'ファイル名の競合'}[value] || '状態未確認';
}

function cloudActions(entries) {
  const files=entries.filter(e=>e.cloud?.available);
  if(!files.length || files.length!==entries.length)return [];
  const actions=[];
  if(files.some(e=>!e.cloud.pinned))actions.push(['この端末に保持',()=>manageCloudFiles(files.filter(e=>!e.cloud.pinned),'pin')]);
  if(files.some(e=>e.cloud.pinned && !e.cloud.folderPins?.length))actions.push(['自動整理に戻す',()=>manageCloudFiles(files.filter(e=>e.cloud.pinned && !e.cloud.folderPins?.length),'unpin')]);
  if(files.every(e=>e.type==='file' && !e.cloud.pinned))actions.push(['端末の空きを増やす',()=>manageCloudFiles(files,'evict')]);
  return actions;
}

async function manageCloudFiles(files,action) {
  let done=0;
  try {
    for(const entry of files) {
      const operation=entry.type==='directory'?`${action}-folder`:action;
      await api('/api/storage/action',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({action:operation,path:entry.path})});
      done++;
    }
    toast(action==='pin'?`${done}件の保持を設定しました。取得はバックグラウンドで続きます。`:action==='unpin'?`${done}件を自動整理に戻しました。`:`${done}件のローカル容量を解放しました。NASの原本は保持しています。`);
  }catch(error){toast(`${done?`${done}件を処理済み。`:''}${error.message}`,true);}
  await refreshManagedStorage();
}

$('#macNasConnect').onclick = async event => {
  const button = event.currentTarget;
  button.disabled = true;
  try {
    const body = {alias:$('#macNasAlias').value.trim(), root:$('#macNasRoot').value.trim(),
      cacheGiB:Number($('#macNasCache').value), freeGiB:Number($('#macNasFree').value)};
    await api('/api/storage/setup', {method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify(body)});
    await refreshManagedStorage();
    toast('NASをホームに追加しました。');
  } catch (error) { toast(error.message,true); }
  finally { button.disabled = false; }
};
let providerRefreshBusy = false;
async function refreshProviderFiles() {
  if (providerRefreshBusy || document.hidden || state.current.side !== "local" ||
      !state.current.entries.some(e=>e.providerManaged && !e.cloud)) return;
  const current = state.current;
  if (current.entries.length > 2000 && document.hasFocus() === false) return;
  providerRefreshBusy = true;
  try {
    const payload = await api("/api/local/list?" + new URLSearchParams({path:current.path}));
    if (state.current !== current || state.openingFolder) return;
    const updates = new Map(payload.entries.map(e=>[e.path,e]));
    const rows = new Map(Array.from(nodes.fileRows.querySelectorAll(".file-entry"),row=>[row.dataset.key,row]));
    for (const entry of current.entries) {
      const next = updates.get(entry.path);
      if (!next || entry.cloud || (entry.providerState === next.providerState && entry.providerSync === next.providerSync)) continue;
      entry.providerSync=next.providerSync;
      entry.providerState = next.providerState;
      const row = rows.get(entryKey(entry));
      if (row) row.querySelector(".cloud-state")?.replaceWith(storageIndicator(entry));
      if (state.selected.has(entryKey(entry))) renderPreviewPane();
    }
  } catch { /* Keep the current view when the provider is unavailable. */ }
  finally { providerRefreshBusy = false; }
}
window.addEventListener("focus",refreshProviderFiles);
setInterval(refreshProviderFiles,15000);

let managedRefreshBusy=false;
async function refreshManagedStorage() {
  if(managedRefreshBusy)return;
  managedRefreshBusy=true;
  try {
    const storage=await api('/api/storage');
    $('#macNasSetup').hidden = !storage.canSetupMac || storage.configured;
    const card=$('#managedStorage');
    card.classList.toggle('hidden',!storage.configured);
    if(!storage.configured)return;
    card.replaceChildren();
    const heading=document.createElement('strong');heading.textContent=`${storage.label} · この端末のストレージ`;
    const detail=document.createElement('p');
    detail.textContent=storage.available?`${formatBytes(storage.bytesUsed)} 使用 / 上限目安 ${formatBytes(storage.cacheLimit)} · 保持指定 ${formatBytes(storage.pinnedBytes)}`:'状態を確認できません。接続の復帰後に更新されます。';
    const note=document.createElement('p');note.className='settings-note';
    note.textContent=storage.available?`未送信 ${storage.queued+storage.uploading}件 · 空き ${formatBytes(storage.minimumFree)} を目標に自動整理 · 保持指定と未送信データは整理対象外です。`:storage.error;
    if(storage.available && storage.connection==='offline')note.textContent='NASに未接続です。取得済みのデータを利用できます。未送信の変更は端末に保持しています。 '+note.textContent;
    const problems=Object.values(storage.errors||{});
    if(problems.length)note.textContent+=` 確認が必要な項目 ${problems.length}件：${problems[0]}`;
    const open=document.createElement('button');open.textContent='ファイルを開く';open.onclick=()=>loadPane(storage.mountRoot,{side:'local',title:storage.label});
    open.disabled = !storage.available;
    const refresh=document.createElement('button');refresh.textContent='状態を更新';refresh.onclick=()=>refreshManagedStorage();
    const usage = document.createElement("meter");
    usage.max = Math.max(1, storage.cacheLimit || 0);
    usage.value = storage.bytesUsed || 0;
    usage.setAttribute("aria-label", "NASのローカル使用量");
    const details = document.createElement("details");
    const summary = document.createElement("summary");
    summary.textContent = "同期と容量の詳細";
    details.append(summary,note);
    details.open = !storage.available || storage.connection === "offline" || problems.length > 0;
    card.append(heading,detail);
    if (storage.available) card.append(usage);
    card.append(open,refresh,details);
    if(state.current.side==='local' && state.current.entries.some(e=>e.cloud)) {
      const currentPath=state.current.path,request=state.paneRequest;
      const payload=await api(`/api/local/list?${new URLSearchParams({path:currentPath})}`);
      if(state.current.path!==currentPath || state.paneRequest!==request)return;
      const updates=new Map(payload.entries.map(e=>[e.path,e.cloud]));
      let changed=false;
      for(const entry of state.current.entries){const cloud=updates.get(entry.path);if(JSON.stringify(cloud)!==JSON.stringify(entry.cloud)){entry.cloud=cloud;changed=true;}}
      if(changed && !document.querySelector('.inline-rename') && nodes.contextMenu.classList.contains('hidden'))renderRows();
    }
  }catch {/* The existing file browser remains usable if the storage service is offline. */}
  finally{managedRefreshBusy=false;}
}
refreshManagedStorage();
setInterval(()=>{if(!document.hidden)refreshManagedStorage();},5000);
