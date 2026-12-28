// Keep recursive results separate from the folder model. Clipboard operations,
// history and the folder's own filter continue to address their original paths.
export function installDeepSearch({
  state, nodes, fileGlyph, loadPane, resetSearch, renderRows, toggleSelection, entryKey, openEntry, toast, organizer
}) {
  const get = id => document.getElementById("deepSearch" + id);
  const extend = get("Extend");
  const button = get("Btn"), dialog = get("Dialog"), input = get("Input");
  const here = get("Here"), tree = get("Tree"), stop = get("Stop");
  const status = get("Status"), results = get("Results");
  let folder, active, timer, recursive = true;
  const save = get("Save");
  const criteria = () => ({kind:"search",path:folder.path,query:input.value.trim(),recursive});
  let refreshTimer, stopped = false;
  function updateSave() {
    if (!folder) return;
    const saved = organizer.isSaved(criteria());
    save.disabled = !input.value.trim();
    save.setAttribute("aria-pressed",String(saved));
    save.textContent = saved ? "保存を解除" : "検索を保存";
    save.title = saved ? "保存した検索は表示中に自動更新します" : "検索条件を左側に保存";
    clearTimeout(refreshTimer);
    if (saved && dialog.open && !stopped) {
      refreshTimer = setTimeout(()=>{
        if (!active && !document.hidden && !results.contains(document.activeElement)) search();
        else updateSave();
      },30000);
    }
  }
  save.addEventListener("click",async()=>{
    const item = criteria();
    save.disabled = true;
    await organizer.edit({...item,remove:organizer.isSaved(item)});
    updateSave();
  });
  const modified = new Intl.DateTimeFormat(undefined,{dateStyle:"short",timeStyle:"short"});

  function cancel() {
    clearTimeout(timer);
    active?.abort();
    active = null;
    stop.hidden = true;
    results.setAttribute("aria-busy","false");
  }

  function close() {
    cancel();
    dialog.close();
  }

  async function choose(hit, reveal) {
    close();
    if (state.current !== folder) return;
    if (!reveal && hit.type === "directory") return openEntry(hit);
    const request = state.paneRequest + 1;
    await loadPane(hit.parent,{side:"local"});
    if (request !== state.paneRequest || state.current.side !== "local" || state.current.path !== hit.parent) return;
    const entry = state.current.entries.find(item=>item.path === hit.path && item.type === hit.type);
    if (!entry) return toast("項目が移動または削除されています",true);
    if (state.query || state.typeFilter !== "all" || state.tagFilters.length) {
      resetSearch();
      renderRows();
    }
    toggleSelection(entry,true);
    state.selectionAnchor = entryKey(entry);
    const row = nodes.fileRows.querySelector('[data-key="' + CSS.escape(entryKey(entry)) + '"]');
    row?.focus({preventScroll:true});
    row?.scrollIntoView({block:"nearest"});
    if (!reveal) openEntry(entry);
  }

  function resultRow(hit) {
    const row = document.createElement("div");
    row.className = "deep-result";
    row.setAttribute("role","listitem");
    const open = document.createElement("button");
    open.type = "button";
    open.className = "deep-open";
    open.title = hit.path;
    const label = document.createElement("span");
    const title = document.createElement("strong");
    title.textContent = hit.name;
    const parent = document.createElement("small");
    parent.textContent = hit.relativeParent || "このフォルダ";
    parent.title = hit.parent;
    label.append(title,parent);
    open.append(fileGlyph(hit),label);
    open.addEventListener("click",()=>choose(hit,false));
    const reveal = document.createElement("button");
    reveal.type = "button";
    reveal.className = "deep-reveal";
    reveal.title = "保存場所で選択";
    reveal.setAttribute("aria-label",hit.name + " を保存場所で選択");
    reveal.textContent = "場所を開く";
    reveal.addEventListener("click",()=>choose(hit,true));
    row.append(open);
    if (hit.modifiedAt) {
      const time = document.createElement("time");
      time.dateTime = hit.modifiedAt;
      time.textContent = modified.format(new Date(hit.modifiedAt));
      time.title = "更新日時 " + time.textContent;
      row.append(time);
    }
    row.append(reveal);
    return row;
  }

  async function run(query, extended = false) {
    const controller = new AbortController();
    active = controller;
    results.setAttribute("aria-busy","true");
    stop.hidden = false;
    status.textContent = "検索中…";
    try {
      const response = await fetch("/api/local/search",{
        method:"POST",signal:controller.signal,headers:{"Content-Type":"application/json"},
        body:JSON.stringify({path:folder.path,query,recursive,extended})
      });
      if (!response.ok) throw Error("検索を開始できませんでした");
      const reader = response.body.getReader(), decoder = new TextDecoder();
      let rest = "", finished = false;
      while (active === controller) {
        const {value,done} = await reader.read();
        if (active !== controller) return;
        if (done) {
          if (!finished) throw Error("検索が途中で終了しました");
          break;
        }
        const lines = (rest + decoder.decode(value,{stream:true})).split("\n");
        rest = lines.pop();
        for (const line of lines) {
          const data = JSON.parse(line);
          if (data.error) { status.textContent = data.error; return; }
          results.append(...data.entries.map(resultRow));
          finished = data.done;
          extend.hidden = !finished || extended || !data.limit;
          const count = (data.done ? "" : "検索中　") + data.matched + "件";
          status.textContent = [count, data.scanned.toLocaleString() + "項目を確認",
            data.skipped ? data.skipped + "フォルダをスキップ" : "", data.limit].filter(Boolean).join(" · ");
        }
      }
    } catch (error) {
      if (active === controller) {
        status.textContent = "検索を完了できませんでした。接続先を確認してください。";
        controller.abort();
      }
    } finally {
      if (active === controller) cancel();
    }
  }

  function search(delay = 0, extended = false) {
    cancel();
    stopped = false;
    updateSave();
    extend.hidden = true;
    results.replaceChildren();
    const query = input.value.trim();
    if (!query) {
      status.textContent = "名前の一部を入力してください";
      return;
    }
    status.textContent = "検索中…";
    if (delay) {
      results.setAttribute("aria-busy","true");
      timer = setTimeout(()=>run(query),delay);
    }
    else void run(query,extended);
  }

  function setScope(includeChildren) {
    recursive = includeChildren;
    here.setAttribute("aria-pressed",String(!recursive));
    tree.setAttribute("aria-pressed",String(recursive));
    search();
  }

  function show(saved) {
    if (state.current.side !== "local" || state.openingFolder || dialog.open) return;
    folder = state.current;
    get("Path").textContent = get("Path").title = folder.path;
    input.value = saved?.query ?? nodes.searchInput.value;
    dialog.showModal();
    input.select();
    setScope(saved?.recursive ?? true);
  }

  button.title = "サブフォルダを含めて検索　" + (/Mac/.test(navigator.platform) ? "⌘⇧F" : "Ctrl+Shift+F");
  button.addEventListener("click",()=>show());
  extend.addEventListener("click",()=>search(0,true));
  dialog.addEventListener("close",()=>{ if (!dialog.open) {clearTimeout(refreshTimer); cancel();} });
  get("Close").addEventListener("click",close);
  get("Form").addEventListener("submit",event=>{ event.preventDefault(); search(); });
  input.addEventListener("input",event=>{ if (!event.isComposing) search(300); else cancel(); });
  input.addEventListener("compositionend",()=>search(300));
  here.addEventListener("click",()=>setScope(false));
  tree.addEventListener("click",()=>setScope(true));
  stop.addEventListener("click",()=>{
    stopped = true;
    clearTimeout(refreshTimer);
    cancel();
    status.textContent = "中止しました · " + results.childElementCount + "件";
    input.focus();
  });
  window.addEventListener("keydown",event=>{
    if (event.defaultPrevented || event.isComposing || button.hidden || !nodes.viewer.classList.contains("hidden")
        || document.querySelector("dialog[open]") || !(event.metaKey || event.ctrlKey)
        || !event.shiftKey || event.key.toLowerCase() !== "f") return;
    event.preventDefault();
    show();
  });
  const update = () => {
    button.hidden = state.current.side !== "local";
    if (dialog.open && state.current !== folder) close();
  };
  update.openSaved = show;
  return update;
}
