// Local folder shortcuts. The server owns the list across app restarts and ports.
(() => {
  "use strict";
  let api, openFolder, toast, section, toggle;
  let paths = [];
  let current = "";
  let busy = false;
  let ready = false;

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
    const pinned = isPinned(current);
    toggle.hidden = !current;
    toggle.disabled = busy;
    toggle.title = label(pinned);
    toggle.setAttribute("aria-label", "このフォルダを" + label(pinned));
    toggle.setAttribute("aria-pressed", String(pinned));
    for (const item of section.querySelectorAll(".favorite-open")) {
      const active = key(item.dataset.favorite) === key(current);
      item.classList.toggle("active", active);
      if (active) item.setAttribute("aria-current", "location");
      else item.removeAttribute("aria-current");
    }
  }

  function render() {
    const previous = Array.from(section.querySelectorAll(".favorite-remove")).indexOf(document.activeElement);
    section.hidden = paths.length === 0;
    section.replaceChildren();
    if (!paths.length) {
      if (previous >= 0) document.getElementById("homeBtn")?.focus();
      return;
    }
    const heading = document.createElement("div");
    heading.className = "side-title";
    heading.textContent = "お気に入り";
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
      open.title = path;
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
    section.append(heading, nav);
    if (previous >= 0) {
      nav.querySelectorAll(".favorite-open")[Math.min(previous, paths.length - 1)].focus();
    }
  }

  // Never add, move or delete a filesystem entry here. A missing folder can still be unpinned.
  async function save(path, pin) {
    if (busy) return;
    const writing = path !== undefined;
    if (writing && !localPath(path)) return;
    busy = true;
    toggle.disabled = true;
    section.setAttribute("aria-busy", "true");
    try {
      const result = await api("/api/favorites", writing ? {
        method: "POST", headers: {"Content-Type": "application/json"},
        body: JSON.stringify({path, pin})
      } : {cache: "no-store"});
      if (!Array.isArray(result?.paths)) throw new Error("お気に入りを読み込めませんでした");
      paths = result.paths.filter(localPath);
      ready = true;
      render();
      if (writing) toast(pin ? "お気に入りに追加しました" : "お気に入りから外しました");
    } catch (error) {
      toast(error.message || "お気に入りを更新できませんでした", true);
    } finally {
      busy = false;
      section.removeAttribute("aria-busy");
      update("local", current);
    }
  }

  function action(path) {
    const pinned = isPinned(path);
    return [label(pinned), () => current && localPath(path) && save(path, !pinned)];
  }

  function init(options) {
    ({api, openFolder, toast} = options);
    section = document.getElementById("favoriteList");
    toggle = document.getElementById("favoriteToggle");
    section.classList.add("side-section");
    section.hidden = !paths.length;
    toggle.classList.add("icon-btn");
    toggle.type = "button";
    toggle.replaceChildren(icon("star"));
    toggle.onclick = () => {
      if (!current) return;
      if (!ready) return save();
      return save(current, !isPinned(current));
    };
    update("local", current);
    return save();
  }

  window.filnioFavorites = {init, update, action};
})();
