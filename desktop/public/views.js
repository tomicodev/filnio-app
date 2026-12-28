const modes = ["list","grid","columns","gallery"];
const groups = ["none","kind","modified","added","created","size"];
const collator = new Intl.Collator(undefined,{sensitivity:"base",numeric:true});
const day = new Intl.DateTimeFormat(undefined,{year:"numeric",month:"long",day:"numeric"});
const sizeLabels = ["1 MB 未満","1 MB ～ 100 MB","100 MB ～ 1 GB","1 GB 以上","サイズ不明"];

function bucket(entry, key, kindFor) {
  if (key === "kind") return kindFor(entry);
  if (key === "size") {
    if (entry.type === "directory" || !Number.isFinite(entry.size)) return 4;
    const mb = entry.size / 1048576;
    return mb < 1 ? 0 : mb < 100 ? 1 : mb < 1024 ? 2 : 3;
  }
  const date = new Date(entry[key + "At"] || NaN);
  return date.setHours(0,0,0,0);
}

// Group the ordered model, not just the DOM. Shift-selection, bulk operations,
// keyboard movement and Quick Look all then follow the same visual order.
export function groupEntries(entries, state, kindFor) {
  const key = state.groupBy;
  if (!key || key === "none") return entries;
  const bins = new Map();
  for (const entry of entries) {
    const value = bucket(entry,key,kindFor);
    if (!bins.has(value)) bins.set(value,[]);
    bins.get(value).push(entry);
  }
  if (bins.size < 2) return entries;
  const dir = key === state.sort ? (state.sortDir === "asc" ? 1 : -1) : (key === "kind" ? 1 : -1);
  return [...bins.keys()].sort((a,b)=>{
    if (key === "kind") {
      if (state.foldersFirst && (a === "フォルダ" || b === "フォルダ")) return a === "フォルダ" ? -1 : 1;
      return collator.compare(a,b) * dir;
    }
    const missing = value => Number.isNaN(value) || (key === "size" && value === 4);
    if (missing(a) !== missing(b)) return missing(a) ? 1 : -1;
    return (a-b)*dir;
  }).flatMap(value=>bins.get(value));
}

function element(tag, className, text) {
  const item = document.createElement(tag);
  item.className = className;
  if (text !== undefined) item.textContent = text;
  return item;
}

export function installViews({state,nodes,api,loadPane,setViewMode,saveSizes,renderRows,updateChrome,kindFor,
  visibleEntries,selectedEntries,entryKey,openEntry,fileGlyph,icon,isImage,isVideo,mediaUrl,formatBytes,storageDescription}) {
  const mode = document.getElementById("viewModeSelect");
  const group = document.getElementById("folderGroup");
  const priority = document.getElementById("foldersFirst");
  const rows = nodes.fileRows;
  let touched = false;
  const save = values => { touched = true; void saveSizes(values); };
  mode.onchange = ()=>setViewMode(mode.value);
  group.onchange = ()=>{
    state.groupBy = group.value;
    save({groupBy:groups.indexOf(group.value)});
    renderRows();
  };
  priority.onchange = ()=>{
    state.foldersFirst = priority.value === "1";
    save({foldersFirst:Number(state.foldersFirst)});
    renderRows();
  };
  document.getElementById("appearanceReset").addEventListener("click",()=>{
    state.groupBy = "none";
    state.foldersFirst = true;
    save({groupBy:0,foldersFirst:1});
    if (state.current.side !== "home") setViewMode("list");
    else { state.viewMode = "list"; save({fileView:0}); }
  });
  const toggle = document.getElementById("viewToggleBtn");
  toggle.title = "リスト・グリッド切替　右クリックでカラム・ギャラリーを選択";
  toggle.addEventListener("contextmenu",event=>{
    event.preventDefault();
    document.getElementById("appearancePanel").showPopover();
    mode.focus();
  });

  function restore(prefs) {
    if (touched) return;
    state.foldersFirst = prefs.foldersFirst !== 0;
    state.groupBy = groups[prefs.groupBy] || "none";
    state.viewMode = modes[prefs.fileView] || state.viewMode;
    if (state.current.side !== "home") { updateChrome(); renderRows(); }
  }

  function populate(entries, renderEntry) {
    rows.classList.toggle("grouped",state.groupBy !== "none");
    const key = state.groupBy;
    const fragment = document.createDocumentFragment();
    let previous, heading;
    for (const entry of entries) {
      if (key !== "none") {
        const value = bucket(entry,key,kindFor);
        if (!Object.is(value,previous)) {
          previous = value;
          const label = key === "kind" ? value : key === "size" ? sizeLabels[value]
            : Number.isNaN(value) ? "日付不明" : day.format(value);
          heading = element("h3","view-group",label);
          fragment.append(heading);
        }
      }
      fragment.append(renderEntry(entry));
    }
    rows.append(fragment);
  }

  function visit(path, selectPath) {
    const request = state.paneRequest + 1;
    void loadPane(path,{side:state.current.side}).then(()=>{
      if (state.paneRequest !== request || state.current.path !== path) return;
      const entry = state.current.entries.find(item=>item.path === selectPath);
      const row = entry ? rows.querySelector('[data-key="'+CSS.escape(entryKey(entry))+'"]') : null;
      if (row) row.click();
      (row || rows).focus({preventScroll:true});
      row?.scrollIntoView({block:"nearest",inline:"nearest"});
    });
  }

  // The current column is the actual file list. Parent and child columns are
  // navigators only, never participants in selection, drags or bulk actions.
  const trail = element("div","column-trail");
  const active = element("div","column-level current-column");
  const activeTitle = element("strong","column-title");
  active.append(activeTitle);
  const ancestors = element("div","column-ancestors");
  const next = element("div","column-level child-column");
  trail.append(ancestors,active,next);
  let origin, parentRequest, childRequest, childPath;

  function stopColumns() {
    parentRequest?.abort();
    childRequest?.abort();
    origin = childPath = null;
    if (trail.isConnected) {
      trail.before(rows);
      trail.remove();
      ancestors.replaceChildren();
      next.replaceChildren();
    }
  }

  async function list(path, signal) {
    const params = new URLSearchParams({path});
    if (state.current.side === "remote") params.set("sessionId",state.sessionId);
    return api("/api/" + state.current.side + "/list?" + params,{signal});
  }

  function columnContent(column,path,entries,highlight,child) {
    const title = element("button","column-title",path.split(/[\\/]/).filter(Boolean).pop() || path);
    title.title = path;
    title.onclick = ()=>visit(path);
    const body = element("div","column-content");
    const folders = entries.filter(e=>child || e.type==="directory");
    folders.sort((a,b)=>a.type!==b.type ? (a.type==="directory" ? -1 : 1) : collator.compare(a.name,b.name));
    let marked;
    for (const entry of folders) {
      const button = element("button","column-link");
      button.title = entry.path;
      button.dataset.path = entry.path;
      button.append(fileGlyph(entry),element("span","column-name",entry.name));
      if (entry.type === "directory") button.append(icon("chevron_right"));
      if (entry.path === highlight) {
        marked = button;
        button.setAttribute("aria-current","location");
      }
      button.onclick = ()=>entry.type === "directory" ? visit(entry.path) : visit(path,entry.path);
      body.append(button);
    }
    if (!folders.length) body.append(element("p","column-note",child ? "空のフォルダ" : "フォルダなし"));
    column.replaceChildren(title,body);
    if (marked) body.scrollTop = Math.max(0,marked.offsetTop-body.clientHeight/2);
  }

  async function parents(location, signal) {
    let path = location.parent, highlight = location.path;
    for (let i=0;i<2 && path && path!==highlight;i++) {
      const column = element("div","column-level parent-column");
      ancestors.prepend(column);
      column.append(element("p","column-note","読み込み中…"));
      (childPath ? next : active).scrollIntoView({block:"nearest",inline:"nearest"});
      try {
        const data = await list(path,signal);
        if (signal.aborted) return;
        columnContent(column,path,data.entries,highlight,false);
        highlight = path;
        path = data.parent;
      } catch {
        if (!signal.aborted) column.replaceChildren(element("p","column-note","上位フォルダを表示できません"));
        return;
      }
    }
  }

  function showColumns() {
    if (!trail.isConnected) { rows.before(trail); active.append(rows); }
    activeTitle.textContent = state.current.title;
    activeTitle.title = state.current.path;
    if (origin === state.current) return;
    origin = state.current;
    parentRequest?.abort();
    childRequest?.abort();
    parentRequest = new AbortController();
    childPath = null;
    next.hidden = true;
    next.replaceChildren();
    ancestors.replaceChildren();
    void parents(origin,parentRequest.signal);
  }

  async function showNext(entry) {
    const path = entry?.type === "directory" && state.selected.size === 1 ? entry.path : null;
    if (childPath === path) return;
    childPath = path;
    childRequest?.abort();
    next.hidden = !path;
    if (!path) { next.replaceChildren(); return; }
    childRequest = new AbortController();
    const signal = childRequest.signal;
    next.replaceChildren(element("p","column-note","読み込み中…"));
    next.scrollIntoView({block:"nearest",inline:"nearest"});
    try {
      const data = await list(path,signal);
      if (!signal.aborted) {
        columnContent(next,path,data.entries,null,true);
        next.scrollIntoView({block:"nearest",inline:"nearest"});
      }
    } catch {
      if (!signal.aborted) next.replaceChildren(element("p","column-note","内容を表示できません"));
    }
  }

  function navigateColumn(forward) {
    if (forward) {
      const selected = selectedEntries();
      if (selected.length === 1 && selected[0].type==="directory") visit(selected[0].path);
    } else if (state.current.parent && state.current.parent!==state.current.path) {
      visit(state.current.parent,state.current.path);
    }
  }

  const stage = element("section","gallery-stage");
  stage.setAttribute("aria-label","ギャラリープレビュー");
  const frame = element("button","gallery-open");
  const caption = element("span","gallery-caption");
  caption.setAttribute("aria-live","polite");
  const previous = element("button","gallery-previous"), following = element("button","gallery-next");
  for (const [button,label,direction] of [[previous,"前の項目",-1],[following,"次の項目",1]]) {
    button.setAttribute("aria-label",label);
    button.append(icon(direction<0 ? "chevron_left" : "chevron_right"));
    button.onclick = ()=>{
      const visible = visibleEntries();
      const target = visible[Number(stage.dataset.index)+direction];
      if (!target) return;
      const row = rows.querySelector('[data-key="'+CSS.escape(entryKey(target))+'"]');
      row?.click();
      row?.focus({preventScroll:true});
    };
  }
  stage.append(previous,frame,following,caption);
  let displayed;

  function showGallery(selected) {
    const visible = visibleEntries();
    const entry = selected || visible.find(entry=>state.selected.has(entryKey(entry)));
    stage.hidden = !entry;
    const index = visible.indexOf(entry);
    stage.dataset.index = String(index);
    previous.disabled = index <= 0;
    following.disabled = index >= visible.length-1;
    rows.querySelector(".gallery-current")?.classList.remove("gallery-current");
    if (!entry) { displayed=null; frame.replaceChildren(); frame.onclick=null; return; }
    const row = rows.querySelector('[data-key="'+CSS.escape(entryKey(entry))+'"]');
    row?.classList.add("gallery-current");
    row?.scrollIntoView({inline:"nearest",block:"nearest"});
    const description = [entry.name,entry.type==="file" && formatBytes(entry.size),storageDescription(entry),
      (index+1)+" / "+visible.length].filter(Boolean).join("　·　");
    caption.textContent = caption.title = description;
    if (displayed === entry) return;
    displayed = entry;
    frame.title = entry.name + " を開く";
    frame.setAttribute("aria-label",frame.title);
    frame.onclick = ()=>openEntry(entry);
    frame.replaceChildren(fileGlyph(entry));
    // Explicitly opening the item is the only way to request online-only data.
    if (entry.type !== "file" || entry.providerManaged || (entry.cloud && !entry.cloud.complete)) return;
    const video = isVideo(entry);
    if ((!isImage(entry) && !video) || (state.current.side === "remote" && video)) return;
    const media = document.createElement(video ? "video" : "img");
    if (video) {
      media.preload = "metadata";
      media.muted = true;
      media.playsInline = true;
    } else { media.alt = entry.name; media.decoding = "async"; }
    media.onerror = ()=>media.replaceWith(fileGlyph(entry));
    media.src = mediaUrl(entry);
    frame.replaceChildren(media);
  }

  function layout() {
    const home = state.current.side === "home";
    const type = home ? "" : state.viewMode;
    mode.value = state.viewMode;
    priority.value = state.foldersFirst ? "1" : "0";
    group.value = state.groupBy;
    nodes.workspace.dataset.view = type;
    if (type !== "columns") stopColumns();
    if (type !== "gallery" && stage.isConnected) {
      stage.remove();
      frame.replaceChildren();
      frame.onclick = displayed = null;
    }
    if (type === "columns") showColumns();
    if (type === "gallery" && !stage.isConnected) rows.before(stage);
  }

  function preview(entry) {
    if (state.viewMode === "gallery") showGallery(entry);
    if (state.viewMode === "columns") void showNext(entry);
    nodes.workspace.classList.toggle("show-source",Boolean(state.clipboard.split && state.clipboard.items.length));
  }

  return {restore,layout,preview,populate,navigateColumn,
    saveMode:value=>save({fileView:modes.indexOf(value)}),
    group:entries=>groupEntries(entries,state,kindFor)};
}
