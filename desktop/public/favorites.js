// Local folder shortcuts. The server owns the list across app restarts and ports.
(() => {
  "use strict";
  let api, openFolder, toast, section, toggle, organizer;
  let paths = [];
  let current = "";
  let busy = false;
  let ready = false;
  let dragging = "";

  function localPath(value) {
    return typeof value === "string" && !value.includes("\0") &&
      /^(?:\/|[A-Za-z]:[\\/]|\\\\[^\\]+\\[^\\]+)/.test(value);
  }

  function key(path) {
    if (!path) return "";
    if (path.startsWith("/")) return path.replace(/\/+$/, "") || "/";
    return path.replace(/\\/g, "/").replace(/\/+$/, "").toLowerCase();
  }

  function name(path) {
    const separator = path.startsWith("/") ? /\// : /[\\/]/;
    const parts = path.split(separator).filter(Boolean);
    return parts.length > 1 ? parts[parts.length - 1] : path;
  }

  function icon(symbol) {
    const span = document.createElement("span");
    span.className = "material-symbols-outlined";
    span.setAttribute("aria-hidden", "true");
    span.textContent = symbol;
    return span;
  }

  function isPinned(path) {
    const target = key(path);
    return paths.some(item => key(item) === target);
  }

  function label(pinned) {
    return pinned ? "お気に入りから外す" : "お気に入りに追加";
  }

  function update(side, path) {
    current = side === "local" && localPath(path) ? path : "";
    if (!toggle) return;
    const remote = organizer.remoteAction();
    const pinned = remote ? remote.pinned : isPinned(current);
    toggle.hidden = !current && !remote;
    const add = section.querySelector(".favorite-add");
    if (add) {
      add.disabled = busy || (remote ? pinned : !window.filnioFiles?.pickFolders && (!current || isPinned(current)));
      add.title = !remote && window.filnioFiles?.pickFolders ? "フォルダを選んで追加" : "現在のフォルダを追加";
      add.setAttribute("aria-label",add.title);
    }
    toggle.disabled = busy;
    toggle.title = label(pinned);
    toggle.setAttribute("aria-label", "このフォルダを" + label(pinned));
    toggle.setAttribute("aria-pressed", String(pinned));
    for (const item of section.querySelectorAll(".favorite-open")) {
      const active = item.dataset.remotePath ? organizer.isRemoteCurrent(item)
        : Boolean(current && key(item.dataset.favorite) === key(current));
      item.classList.toggle("active", active);
      if (active) item.setAttribute("aria-current", "location");
      else item.removeAttribute("aria-current");
    }
  }

  function render() {
    const previous = Array.from(section.querySelectorAll(".favorite-remove")).indexOf(document.activeElement);
    section.hidden = false;
    section.replaceChildren();
    const heading = document.createElement("div");
    heading.className = "side-title";
    heading.textContent = "お気に入り";
    heading.title = "見出しへドロップすると登録、登録済みのローカルフォルダへドロップするとコピー";
    const nav = document.createElement("nav");
    nav.className = "side-list";
    nav.setAttribute("aria-label", heading.textContent);
    for (const path of paths) {
      const row = document.createElement("div");
      row.className = "favorite-row";
      const open = document.createElement("button");
      open.type = "button";
      open.className = "side-item favorite-open";
      open.dataset.favorite = path;
      open.title = path + "\nここにドロップするとコピー\nドラッグまたは Alt + ↑ / ↓ で順序を変更";
      open.draggable = true;
      open.addEventListener("dragstart",event=>{
        dragging = path;
        event.dataTransfer.setData("application/x-filnio-favorite","1");
        event.dataTransfer.effectAllowed = "move";
      });
      open.addEventListener("dragend",()=>{ dragging = ""; });
      open.addEventListener("keydown",event=>{
        if (!event.altKey || !["ArrowUp","ArrowDown"].includes(event.key)) return;
        event.preventDefault();
        const index = paths.indexOf(path) + (event.key === "ArrowUp" ? -1 : 1);
        if (index >= 0 && index < paths.length) void save(path,true,index);
      });
      const over = event=>{
        if (!dragging) return;
        event.stopPropagation();
        event.preventDefault();
        event.dataTransfer.dropEffect = "move";
        row.classList.toggle("reorder-before",paths.indexOf(dragging)>paths.indexOf(path));
        row.classList.toggle("reorder-after",paths.indexOf(dragging)<paths.indexOf(path));
      };
      const reset = ()=>row.classList.remove("reorder-before","reorder-after");
      row.addEventListener("dragover",over);
      row.addEventListener("dragenter",over);
      row.addEventListener("dragleave",reset);
      row.addEventListener("drop",event=>{
        if (!dragging) return;
        event.stopPropagation();
        event.preventDefault();
        reset();
        if (path !== dragging) void save(dragging,true,paths.indexOf(path));
        dragging = "";
      });
      const caption = document.createElement("span");
      const text = document.createElement("strong");
      text.textContent = name(path);
      caption.append(text);
      if (paths.some(other => other !== path && name(other) === name(path))) {
        const detail = document.createElement("small");
        detail.textContent = path;
        caption.append(detail);
      }
      open.append(icon("folder"), caption);
      open.addEventListener("click", () => openFolder(path));

      const remove = document.createElement("button");
      remove.type = "button";
      remove.className = "favorite-remove";
      remove.title = label(true);
      remove.setAttribute("aria-label", path + " を" + label(true));
      remove.append(icon("close"));
      remove.addEventListener("click", () => save(path, false));
      row.append(open, remove);
      nav.append(row);
    }
    const add = document.createElement("button");
    add.className = "favorite-add icon-btn";
    add.type = "button";
    add.append(icon("add"));
    add.onclick = async () => {
      const remote = organizer.remoteAction();
      if (remote) return remote.toggle();
      try { await pinFolders(window.filnioFiles?.pickFolders ? await window.filnioFiles.pickFolders() : [current]); }
      catch { toast("フォルダを選択できませんでした",true); }
    };
    heading.append(add);
    section.append(heading, nav);
    organizer.renderRemote(nav);
    if (!nav.children.length) {
      const hint = document.createElement("div");
      hint.className = "favorite-hint";
      hint.textContent = "フォルダをここにドラッグ";
      section.append(hint);
    }
    if (previous >= 0) {
      (nav.querySelectorAll(".favorite-open")[Math.min(previous, paths.length - 1)] || add).focus();
    }
  }

  // Never add, move or delete a filesystem entry here. A missing folder can still be unpinned.
  async function save(path, pin, moveTo) {
    if (busy) return;
    const writing = path !== undefined;
    if (writing && !localPath(path)) return;
    busy = true;
    toggle.disabled = true;
    section.setAttribute("aria-busy", "true");
    try {
      const result = await api("/api/favorites", writing ? {
        method: "POST", headers: {"Content-Type": "application/json"},
        body: JSON.stringify({path, pin, moveTo})
      } : {cache: "no-store"});
      if (!Array.isArray(result?.paths)) throw new Error("お気に入りを読み込めませんでした");
      paths = result.paths.filter(localPath);
      ready = true;
      render();
      if (writing) window.dispatchEvent(new Event("favorites-changed"));
      if (moveTo !== undefined) section.querySelectorAll(".favorite-open")[moveTo]?.focus();
      else if (writing) toast(pin ? "お気に入りに追加しました" : "お気に入りから外しました");
    } catch (error) {
      toast(error.message || "お気に入りを更新できませんでした", true);
    } finally {
      busy = false;
      section.removeAttribute("aria-busy");
      update("local", current);
    }
  }

  async function pinFolders(items) {
    if (busy) return toast("お気に入りを更新中です");
    for (const path of new Set(items.filter(localPath))) {
      if (!isPinned(path)) await save(path,true);
    }
  }

  function action(path) {
    const pinned = isPinned(path);
    return [label(pinned), () => current && localPath(path) && save(path, !pinned)];
  }

  function init(options) {
    ({api, openFolder, toast, organizer} = options);
    section = document.getElementById("favoriteList");
    toggle = document.getElementById("favoriteToggle");
    section.classList.add("side-section");
    render();
    toggle.classList.add("icon-btn");
    toggle.type = "button";
    toggle.replaceChildren(icon("star"));
    toggle.onclick = () => {
      const remote = organizer.remoteAction();
      if (remote) return remote.toggle();
      if (!current) return;
      if (!ready) return save();
      return save(current, !isPinned(current));
    };
    update("local", current);
    return save();
  }

  window.filnioFavorites = {init, update, action, pinFolders, reload:()=>save(), refresh:()=>{
    if (section) {render(); update("local",current);}
  }};
})();
