import {compareFolders,prepareLocal,enqueueLocal} from "./local-transfers.js";

// A second, same-origin workspace owns its own selection, history, tabs and connection.
// Only the parent creates frames. Neither credentials nor file paths go into frame URLs.
export function installPanes(ctx) {
  const {state,nodes,api,loadPane,setSidebar,selectedEntries,captureView,toast,askConfirm,
    startTransfer,updateSelectionStatus,renderPreviewPane} = ctx;
  const root = document.documentElement;
  const toggle = document.getElementById("splitToggle");
  const hostFrame = window.frameElement;
  const child = hostFrame?.id === "secondPane" && typeof hostFrame.attachPane === "function";
  const actions = document.getElementById("paneActions");
  const copy = document.getElementById("paneCopy"), move = document.getElementById("paneMove");
  const swap = document.getElementById("paneSwap");
  const compare = document.getElementById("paneCompare");
  let pair, peer, frame, divider, wasOpen, previous, target, timeout;
  const own = {state, sync, refresh, receive, focus, changedClip, present, occupied, startTransfer,
    connect, go: path => loadPane(path,{side:"local"}), activate, reloadFavorites:()=>window.filnioFavorites.reload()};
  if (child) {
    root.classList.add("secondary");
    if (parent.filnioFiles) window.filnioFiles = parent.filnioFiles;
  }
  const direction = () => {
    const first = child !== Boolean(pair?.swapped);
    return (child ? parent.innerWidth : innerWidth) <= 820 ? (first ? "上" : "下") : (first ? "左" : "右");
  };
  function present() {
    return !state.openingFolder && (state.current.side === "local" || (state.current.side === "remote" && state.sessionId));
  }
  function occupied() {
    return state.openingFolder || Boolean(document.querySelector("dialog[open],.inline-rename")) ||
      !nodes.viewer.classList.contains("hidden") || ctx.connecting() || state.clipboard.busy;
  }
  function activate(active) {
    root.classList.toggle("pane-active",active);
  }
  function focus() {
    window.focus();
    const item = nodes.fileRows.querySelector(".file-entry.selected") || nodes.fileRows;
    (state.current.side === "home" ? nodes.homeSearchInput : item).focus({preventScroll:true});
  }
  function sync() {
    const active = Boolean(pair);
    root.classList.toggle("dual",active);
    root.classList.toggle("swapped",Boolean(pair?.swapped));
    toggle.setAttribute("aria-pressed",String(active));
    toggle.title = active ? "分割表示を終了" : "左右に分割";
    toggle.setAttribute("aria-label",toggle.title);
    swap.hidden = !active;
    actions.hidden = !active;
    if (!active) { activate(false); return; }
    const side = direction(), destination = peer.state.current;
    compare.disabled = !present() || !peer.present() || pair.busy || state.current.side!=="local" ||
      destination.side!=="local" || state.current.path===destination.path;
    compare.title = "この側から"+side+"側へ差分をコピー";
    swap.title = ["上","下"].includes(side) ? "上下を入れ替える" : "左右を入れ替える";
    swap.setAttribute("aria-label",swap.title);
    const available = present() && peer.present() && !pair.busy && state.selected.size > 0 &&
      !(destination.side === "remote" && state.current.side === "remote") &&
      !(destination.side === "local" && state.current.side === "local" && destination.path === state.current.path);
    for (const [control,verb] of [[copy,"コピー"],[move,"移動"]]) {
      control.disabled = !available;
      control.textContent = side + "へ" + verb;
      control.title = !peer.present() ? side + "側のフォルダを開いてください" :
        side + "の「" + destination.path + "」へ" + verb;
    }
    const pending = pair.pending && state.transfers.get(pair.pending);
    actions.querySelector("span").textContent = pair.busy || (pending && ["running","queued"].includes(pending.status)) ? "処理中…" :
      !present() || !peer.present() ? "両側にフォルダを開いてください" :
      destination.side === "remote" && state.current.side === "remote" ? "サーバー間の直接転送はできません" :
      destination.side === "local" && state.current.side === "local" && destination.path === state.current.path
        ? "反対側に別のフォルダを開いてください" : "送り先　" + (destination.side === "remote" ? peer.state.remoteLabel + " / " : "") + destination.title;
    actions.querySelector("span").title = destination.path;
  }
  function update() {
    if (pair) { sync(); peer.sync(); }
  }
  function changedClip(tray) {
    state.clipboard = tray;
    if (present()) { updateSelectionStatus(); renderPreviewPane(); }
  }
  function shareClip() {
    if (!pair) return;
    pair.clipOwner = own;
    peer.changedClip(state.clipboard);
  }
  function passPaste() {
    if (!pair || pair.clipOwner !== peer || peer.state.clipboard !== state.clipboard || !state.clipboard.items.length) return false;
    const tray = state.clipboard;
    void receive(peer,tray.items,tray.mode,tray);
    return true;
  }
  async function refresh() {
    if (!present() || occupied()) return;
    const {path,side,title} = state.current;
    const view = captureView();
    view.focus = "";
    await loadPane(path,{side,title,view,skipRecent:true,skipHistory:true,peerRefresh:true});
  }
  function connect(other,shared) {
    peer = other;
    pair = shared;
    setSidebar(false);
    sync();
  }
  function resize(percent) {
    const min = Math.min(50, 40500 / innerWidth);
    const value = Math.max(min,Math.min(100-min,percent));
    root.style.setProperty("--pane-width",value + "%");
    divider.setAttribute("aria-valuenow",String(Math.round(value)));
    divider.setAttribute("aria-valuemin",String(Math.floor(min)));
    divider.setAttribute("aria-valuemax",String(Math.ceil(100-min)));
  }
  function createDivider() {
    const bar = document.createElement("div");
    bar.id = "paneDivider";
    bar.tabIndex = 0;
    bar.setAttribute("role","separator");
    bar.setAttribute("aria-orientation","vertical");
    bar.setAttribute("aria-label","左右の幅を調整");
    bar.title = "ドラッグで幅を変更、ダブルクリックで均等に戻す";
    bar.ondblclick = ()=>resize(50);
    bar.onpointerdown = event => {
      if (event.button !== 0) return;
      bar.setPointerCapture(event.pointerId);
    };
    bar.onpointermove = event => {
      if (bar.hasPointerCapture(event.pointerId)) resize(event.clientX * 100 / innerWidth);
    };
    bar.onkeydown = event => {
      if (!["ArrowLeft","ArrowRight","Home"].includes(event.key)) return;
      event.preventDefault();
      event.stopPropagation();
      resize(event.key==="Home" ? 50 : Number(bar.getAttribute("aria-valuenow")) + (event.key==="ArrowLeft" ? -3 : 3));
    };
    return bar;
  }
  function reset() {
    clearTimeout(timeout);
    if (frame) { frame.attachPane = null; frame.remove(); }
    divider?.remove();
    frame = divider = pair = peer = null;
    toggle.disabled = false;
    root.style.removeProperty("--pane-width");
    setSidebar(wasOpen);
    sync();
  }
  async function close() {
    if (!pair) return;
    if (pair.busy || own.occupied() || peer.occupied()) return toast("処理や編集中の操作を終えてから閉じてください");
    if (peer.state.sessionId && [...state.transfers.values()].some(job=>job.direction!=="local" && ["running","queued"].includes(job.status))) {
      return toast("転送が完了してから閉じてください");
    }
    if (peer.state.sessionId) {
      const id = peer.state.sessionId;
      if (!await askConfirm({title:"分割表示を終了", message:peer.state.remoteLabel+" との接続を切断して閉じますか？",confirmLabel:"切断して閉じる"})) return;
      if (!peer || peer.state.sessionId !== id || pair.busy || peer.occupied()) return;
      try { await ctx.sessionRequest("disconnect",id); }
      catch { return toast("接続状態を確認してから閉じてください",true); }
    }
    previous = peer.state.current.side === "local" ? peer.state.current.path : "";
    if (pair.clipOwner === peer && state.clipboard.items[0]?.side==="remote") changedClip({items:[],mode:""});
    reset();
    focus();
  }
  function open(path) {
    if (child) return;
    if (frame) return;
    wasOpen = nodes.app.dataset.sidebar === "open";
    target = path || previous || (state.current.side === "local" ? state.current.path : "");
    frame = document.createElement("iframe");
    frame.id = "secondPane";
    frame.title = "第2ファイルペイン";
    frame.referrerPolicy = "no-referrer";
    frame.allowFullscreen = true;
    toggle.disabled = true;
    frame.attachPane = async other => {
      if (!frame || pair) return;
      clearTimeout(timeout);
      toggle.disabled = false;
      divider = createDivider();
      document.body.append(divider);
      const shared = {close,swapped:false,busy:false,clipOwner:own};
      other.state.transfers = state.transfers;
      other.state.clipboard = state.clipboard;
      connect(other,shared);
      other.connect(own,shared);
      resize(50);
      activate(true);
      nodes.breadcrumb.scrollLeft = nodes.breadcrumb.scrollWidth;
      if (target) await other.go(target);
      update();
    };
    frame.src = document.getElementById("compatFooter") ? "/compat/pane" : "/";
    timeout = setTimeout(()=>{reset();toast("分割表示を開始できませんでした",true);},20000);
    document.body.append(frame);
  }
  function toggleSplit() {
    if (pair) return pair.close();
    const selection = selectedEntries();
    const folder = state.current.side==="local" && selection.length===1 && selection[0].type==="directory";
    open(folder ? selection[0].path : "");
  }
  function openAcross(entry) {
    if (!pair) return open(entry.path);
    if (!pair.busy && !peer.occupied()) return peer.go(entry.path);
  }
  function menu(items) {
    const list = [];
    if (items.length===1 && items[0].type==="directory" && state.current.side==="local") {
      list.push([direction()+"側で開く",()=>openAcross(items[0])]);
    }
    if (pair && !copy.disabled) {
      list.push([copy.textContent,()=>peer?.receive(own,items,"copy")],[move.textContent,()=>peer?.receive(own,items,"move")]);
    }
    return list;
  }

  // A transfer is bound to the source, destination and sessions visible at confirmation.
  // Cross-pane transfers never merge or overwrite an existing item.
  async function receive(source,items,mode,tray,subfolder) {
    if (!items.length || !pair || source!==peer || pair.busy) return;
    if (!present() || !source.present() || occupied() || source.occupied()) return toast("両側のフォルダを確認してください");
    const origin = source.state;
    const from = tray ? {side:items[0].side,path:tray.source} : origin.current;
    const dest = state.current;
    const destPath = subfolder || dest.path;
    const sourceSession = origin.sessionId, destSession = state.sessionId;
    if (from.side==="remote" && (!sourceSession || (tray && sourceSession!==tray.sessionId))) return toast("転送元を選び直してください",true);
    if (from.side==="remote" && dest.side==="remote") return toast("サーバー間の直接転送はできません",true);
    const local = from.side==="local" && dest.side==="local";
    const moving = mode==="move";
    const verb = moving ? "移動" : "コピー";
    const normalize = p => /^[a-z]:|^\\\\/i.test(p) ? p.replaceAll("\\","/").toLowerCase().replace(/\/+$/,"") : p;
    if (local) {
      const folder = normalize(destPath);
      if (normalize(from.path)===folder) return toast("別のフォルダを選択してください",true);
      if (items.some(e=>e.type==="directory" && (folder===normalize(e.path) || folder.startsWith(normalize(e.path)+"/"))))
        return toast("フォルダ自身やその配下には転送できません",true);
    }
    const group = pair;
    const originFolder = origin.current;
    const current = () => pair===group && state.current===dest && origin.current===originFolder &&
      origin.sessionId===sourceSession && state.sessionId===destSession && present() && source.present();
    let batch = items.map(({name,path,type})=>({name,path,type}));
    group.busy = true;
    update();
    try {
      let extra = "";
      if (local) {
        batch = await prepareLocal(api,batch,destPath,moving);
        if (!batch?.length) return;
        const conflicts = batch.filter(e=>e.newName);
        if (conflicts.length) extra = "\n\n同名の " + conflicts.length + " 件は別名で保存します。\n" +
          conflicts.slice(0,3).map(e=>e.name+" → "+e.newName).join("\n");
      }
      if (!current()) return toast("場所が変わりました。もう一度選択してください");
      const start = (from.side==="remote" ? origin.remoteLabel+"  " : "") + from.path;
      const finish = (dest.side==="remote" ? state.remoteLabel+"  " : "") + destPath;
      const details = (batch.length===1 ? batch[0].name : batch.length+"件") +
        "\n\n元　"+start+"\n先　"+finish+extra+
        (moving && !local ? "\n\n転送と照合の後に元の項目を削除します。" : "");
      if (!await askConfirm({title:batch.length+"件を"+verb, message:details,confirmLabel:verb})) return;
      if (!current() || source.occupied() || (tray && state.clipboard!==tray)) return toast("場所が変わったため中止しました",true);
      if (local) {
        const result = await enqueueLocal(api,batch,destPath,moving);
        group.pending = result.jobId;
        if (!state.transfers.has(result.jobId)) state.transfers.set(result.jobId,result.job);
      } else {
        const upload = dest.side==="remote";
        if (!await (upload ? startTransfer : source.startTransfer)({
          direction:upload?"upload":"download",items:batch,destinationDir:destPath,label:verb+" ("+batch.length+"件)",move:moving
        })) return;
      }
      if (tray && state.clipboard===tray) {
        const accepted = new Set(batch.map(item=>item.path));
        const rest = tray.items.filter(item=>!accepted.has(item.path));
        const next = rest.length ? {...tray,items:rest} : {items:[],mode:""};
        changedClip(next);
        source.changedClip(next);
      }
    } catch (error) {
      const message = /EXDEV/.test(error.message) ? "別のドライブです。コピー後に内容を確認してください。" : error.message;
      toast(message,true);
    } finally {
      group.busy = false;
      update();
    }
  }

  let highlighted;
  function leave() { highlighted?.classList.remove("drop-target"); highlighted = null; }
  function fromPeer(event) {
    return peer?.state.dragItems?.length && Array.from(event.dataTransfer?.types||[]).includes("application/x-filehub");
  }
  nodes.fileRows.addEventListener("dragover",event=>{
    if (!fromPeer(event)) return;
    event.preventDefault();
    event.stopPropagation();
    const row = event.target.closest(".file-entry.directory") || nodes.fileRows;
    if (highlighted!==row) { leave(); highlighted=row; row.classList.add("drop-target"); }
    event.dataTransfer.dropEffect = "copy";
  },true);
  nodes.fileRows.addEventListener("dragleave",event=>{ if (!nodes.fileRows.contains(event.relatedTarget)) leave(); });
  nodes.fileRows.addEventListener("drop",event=>{
    if (!fromPeer(event)) return;
    event.preventDefault();
    event.stopPropagation();
    leave();
    const path = event.target.closest(".file-entry.directory")?.dataset.path;
    const items = peer.state.dragItems;
    peer.state.dragItems = null;
    void receive(peer,items,"copy",null,path);
  },true);
  for (const event of ["pointerdown","focusin"]) document.addEventListener(event,()=>{
    if (!peer) return;
    activate(true); peer.activate(false);
  },true);
  const pathObserver = new ResizeObserver(()=>{
    if (pair) nodes.breadcrumb.scrollLeft = nodes.breadcrumb.scrollWidth;
  });
  pathObserver.observe(nodes.breadcrumb);
  window.addEventListener("resize",()=>{ if (divider) {resize(+divider.getAttribute("aria-valuenow")); update();} });
  window.addEventListener("keydown",event=>{
    if (event.isComposing || event.defaultPrevented || document.querySelector("dialog[open]") || !nodes.viewer.classList.contains("hidden")) return;
    if (event.key==="F6" && !event.altKey && !event.ctrlKey && !event.metaKey) {
      event.preventDefault();
      if (!event.repeat) peer ? peer.focus() : toggleSplit();
    }
  });
  window.addEventListener("storage",event=>{
    if (event.key==="filnio.theme" && event.newValue) {state.theme=event.newValue;ctx.applyTheme();}
  });
  window.addEventListener("favorites-changed",()=>peer?.reloadFavorites());
  toggle.onclick = toggleSplit;
  swap.onclick = ()=>{
    if (!pair || pair.busy) return;
    pair.swapped = !pair.swapped;
    update();
  };
  copy.onclick = ()=>peer?.receive(own,selectedEntries(),"copy");
  move.onclick = ()=>peer?.receive(own,selectedEntries(),"move");
  compare.onclick = ()=>{
    if (!pair || compare.disabled || occupied() || peer.occupied()) return;
    const source = state.current, destination = peer.state.current, group = pair;
    void compareFolders(api,source.path,destination.path,()=>pair===group && source===state.current &&
      destination===peer.state.current && present() && peer.present() && !peer.occupied(),toast);
  };
  return {
    child, update, shareClip, passPaste, toggleSplit, menu,
    ready:()=>child && hostFrame.attachPane?.(own),
    active:()=>Boolean(pair),
    peerRefresh:()=>peer?.refresh(),
    samePath:()=>{
      if (peer && state.current.side==="local" && peer.state.current.side==="local" &&
          state.current.path===peer.state.current.path) void peer.refresh();
    }
  };
}
