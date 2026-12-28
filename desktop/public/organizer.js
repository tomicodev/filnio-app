// Labels and saved searches use the profile, independent of the application's temporary port.
const $ = selector => document.querySelector(selector);
const colors = ["赤","オレンジ","黄","緑","青","紫","グレー"];
function element(tag, cls = "", text = "") {
  const el = document.createElement(tag);
  el.className = cls;
  el.textContent = text;
  return el;
}
function button(cls,label,run) {
  const el = element("button",cls,label);
  el.type = "button";
  el.onclick = run;
  return el;
}
function dot(color) {
  const el = element("i","tag-dot");
  el.dataset.color = color;
  el.setAttribute("aria-hidden","true");
  return el;
}
function shortcut(nav,caption,detail,mark,run,remove) {
  const row = element("div","favorite-row");
  const open = button("side-item favorite-open","",run);
  const label = element("span");
  label.append(element("strong","",caption),element("small","",detail));
  open.append(mark,label);
  open.title = caption + "\n" + detail;
  const unpin = button("favorite-remove","×",remove);
  unpin.title = caption + " を一覧から外す";
  unpin.setAttribute("aria-label",unpin.title);
  row.append(open,unpin);
  nav.append(row);
  return open;
}
export function installOrganizer(ctx) {
  const {state,nodes,api,toast,icon,renderRows,loadPane,openRecentPlace,closeSidebarOnNarrow} = ctx;
  let data = {tags:[],searches:[],remote:[]};
  const byPath = new Map();
  const channel = typeof BroadcastChannel==="function" ? new BroadcastChannel("filnio-organizer") : null;
  let generation = 0, timer, extra = ()=>({});
  async function edit(patch) {
    const index = ++generation;
    try {
      const next = await api("/api/organizer",patch ? {
        method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(patch)
      } : {cache:"no-store"});
      if (patch) channel?.postMessage("reload");
      if (generation !== index) return true;
      const changed = JSON.stringify(next.tags) !== JSON.stringify(data.tags);
      data = next;
      byPath.clear();
      for (const tag of data.tags) {
        for (const path of tag.paths) {
          if (!byPath.has(path)) byPath.set(path,[]);
          byPath.get(path).push(tag);
        }
      }
      window.filnioFavorites.refresh();
      renderSearches();
      if (changed && state.current.side==="local" && !$(".inline-rename")) renderRows();
      else syncFilters();
      return true;
    } catch (error) { toast(error.message,true); return false; }
  }
  if (channel) channel.onmessage = () => void edit();
  function referencesChanged() {
    if (!data.tags.length && !data.searches.length) return;
    clearTimeout(timer);
    timer = setTimeout(()=>{void edit(); channel?.postMessage("reload");},120);
  }

  function remoteAction(path=state.current.path) {
    if (state.current.side!=="remote" || !path) return null;
    const {serverId="",configHost=""} = state.remoteConnection || {};
    if (!serverId && !configHost) return null;
    const pinned = data.remote.some(row=>row.path===path && row.serverId===serverId && row.configHost===configHost);
    return {pinned,toggle:()=>edit({kind:"remote",path,serverId,configHost,remoteLabel:state.remoteLabel,remove:pinned})};
  }
  function renderRemote(nav) {
    for (const item of data.remote) {
      const remove = ()=>edit({...item,kind:"remote",remove:true});
      const open = shortcut(nav,item.path.split("/").filter(Boolean).at(-1) || "/",item.remoteLabel+"  "+item.path,
        icon("dns"),()=>{closeSidebarOnNarrow(); void openRecentPlace(item);},remove);
      open.classList.add("remote-favorite");
      open.dataset.hostKey = JSON.stringify([item.serverId,item.configHost]);
      open.dataset.remotePath = item.path;
    }
  }
  function isRemoteCurrent(button) {
    const {serverId="",configHost=""} = state.remoteConnection || {};
    return state.current.side==="remote" && button.dataset.remotePath===state.current.path &&
      button.dataset.hostKey===JSON.stringify([serverId,configHost]);
  }
  function isSaved(query) {
    return data.searches.some(s=>s.query===query.query && s.path===query.path && s.recursive===query.recursive);
  }
  async function searchAgain(item) {
    closeSidebarOnNarrow();
    if (state.current.side!=="local" || state.current.path!==item.path) {
      const request = state.paneRequest+1;
      await loadPane(item.path,{side:"local"});
      if (state.paneRequest!==request || state.current.path!==item.path || state.current.side!=="local") return;
    }
    ctx.runSearch(item);
  }
  function renderSearches() {
    const section = $("#savedSearches");
    section.hidden = !data.searches.length;
    const nav = element("nav","side-list");
    for (const item of data.searches) {
      const detail = (item.recursive?"配下も検索":"この階層のみ") + "  " + item.path;
      shortcut(nav,item.query,detail,icon("search"),()=>searchAgain(item),
        ()=>edit({...item,kind:"search",remove:true})).classList.add("saved-search");
    }
    section.replaceChildren(element("div","side-title","保存した検索"),nav);
  }
  function matches(entry) {
    return state.tagFilters.every(name=>byPath.get(entry.path)?.some(t=>t.name===name));
  }
  function decorate(entry,name) {
    if (state.current.side!=="local") return;
    const tags = byPath.get(entry.path);
    if (!tags?.length) return;
    const dots = element("span","tag-dots");
    dots.title = tags.map(t=>t.name).join("、");
    dots.setAttribute("aria-label","タグ " + dots.title);
    dots.setAttribute("role","img");
    dots.append(...tags.slice(0,3).map(t=>dot(t.color)));
    name.prepend(dots);
  }
  function syncFilters() {
    const list = $("#tagList");
    const active = state.current.side==="local";
    state.tagFilters = active ? state.tagFilters.filter(t=>data.tags.some(item=>item.name===t)) : [];
    list.hidden = !active || !data.tags.length;
    list.replaceChildren();
    if (list.hidden) return;
    const available = new Set();
    for (const entry of state.current.entries) byPath.get(entry.path)?.forEach(tag=>available.add(tag.name));
    const header = element("div","side-title","タグで絞り込む");
    header.title = "このフォルダ内で選んだタグをすべて含む項目を表示";
    list.append(header);
    for (const {name,color} of data.tags) {
      const selected = state.tagFilters.includes(name);
      if (!selected && !available.has(name)) continue;
      const filter = button("tag-filter","",()=>{
        state.tagFilters = selected ? state.tagFilters.filter(n=>n!==name) : [...state.tagFilters,name];
        renderRows();
      });
      filter.setAttribute("aria-pressed",String(selected));
      filter.title = name;
      filter.append(dot(color),element("span","",name));
      if (selected) filter.append(icon("check"));
      list.append(filter);
    }
    list.hidden = list.children.length===1;
  }
  function tagEditor(entries) {
    const dialog = element("dialog","organizer-dialog");
    dialog.id = "tagEditor";
    dialog.setAttribute("aria-label","タグを編集");
    const paths = entries.map(e=>e.path);
    const add = new Map(), drop = new Set();
    const choices = element("div","tag-choices");
    const editor = element("div","tag-editor");
    const field = element("input");
    field.id = "tagName";
    field.maxLength = 36;
    field.placeholder = "新しいタグ";
    field.setAttribute("aria-label",field.placeholder);
    const color = element("select");
    color.id = "tagColor";
    color.setAttribute("aria-label","色");
    colors.forEach((c,i)=>color.append(new Option(c,String(i))));
    const error = element("p","tag-error");
    error.setAttribute("role","status");
    const footer = element("footer");
    const apply = button("primary","適用",async()=>{
      if (field.value.trim() && !create()) return;
      apply.disabled = true;
      const success = await edit({kind:"tags",paths,add:[...add.values()],drop:[...drop]});
      apply.disabled = false;
      if (success) dialog.close();
    });
    apply.id = "tagApply";
    const labels = new Map();
    function option(tag,selected,partial=false) {
      const chip = button("tag-choice","",()=>{
        selected = !selected;
        partial = false;
        if (selected) {add.set(tag.name,tag); drop.delete(tag.name);}
        else {add.delete(tag.name); drop.add(tag.name);}
        paint();
      });
      function paint() {
        chip.setAttribute("aria-pressed",partial ? "mixed" : String(selected));
        chip.replaceChildren(dot(tag.color),element("span","",tag.name));
        if (selected || partial) chip.append(icon(partial?"remove":"check"));
      }
      paint();
      choices.append(chip);
      labels.set(tag.name,chip);
    }
    for (const tag of data.tags) {
      const selected = new Set(tag.paths);
      const count = paths.filter(path=>selected.has(path)).length;
      option({name:tag.name,color:tag.color},count===paths.length,count>0 && count<paths.length);
    }
    function create() {
      const name = field.value.trim().normalize("NFC");
      if (!name) { field.focus(); return false; }
      if (labels.has(name)) {
        error.textContent = "同じ名前のタグがあります。上の一覧から選択してください。";
        labels.get(name).focus(); return false;
      }
      const tag = {name,color:Number(color.value)};
      add.set(name,tag);
      option(tag,true);
      field.value = error.textContent = "";
      color.selectedIndex = (color.selectedIndex+1)%colors.length;
      field.focus();
      return true;
    }
    field.onkeydown = e=>{
      if (e.key==="Enter" && !e.isComposing) {e.preventDefault();create();}
    };
    const createButton = button("","追加",create);
    createButton.id = "tagAdd";
    editor.append(field,color,createButton);
    footer.append(button("","キャンセル",()=>dialog.close()),apply);
    dialog.append(element("h2","",entries.length+"件のタグを編集"),
      element("p","","複数選べます。タグはこの端末のFILNIOに保存されます。"),choices,editor,error,footer);
    dialog.onclose = ()=>dialog.remove();
    document.body.append(dialog);
    dialog.showModal();
    field.focus();
  }
  function actions(entries) {
    if (state.current.side==="local") return [["タグを編集",()=>tagEditor(entries)]];
    const remote = entries.length===1 && entries[0].type==="directory" && remoteAction(entries[0].path);
    return remote ? [[remote.pinned?"お気に入りから外す":"お気に入りに追加",remote.toggle]] : [];
  }

  function commands() {
    const entries = ctx.selectedEntries();
    const browsing = state.current.side!=="home";
    const registry = new Map();
    function register(name,run) {
      if (name && !registry.has(name)) registry.set(name,run);
    }
    const unique = source=>source.forEach(([name,run])=>register(name,run));
    if (entries.length===1) unique(ctx.entryCommands(entries[0]));
    else if (entries.length>1) unique(ctx.selectionCommands(entries));
    if (browsing) {
      register("新規フォルダ",ctx.makeFolder);
      if (state.current.parent) register("親フォルダを開く",()=>loadPane(state.current.parent,{side:state.current.side}));
      register("表示オプションを標準に戻す",()=>$("#appearanceReset").click());
      unique(ctx.clipboardActions());
      register("名前で検索",()=>nodes.searchInput.focus());
      for (const [id,prefix] of [["folderSort","並べ替え"],["folderGroup","グループ"],["typeFilter","絞り込み"],["foldersFirst","フォルダ優先"]]) {
        const select = $("#"+id);
        for (const option of select.options) {
          if (option.disabled) continue;
          register(prefix+"　"+option.textContent,()=>{
            select.value = option.value;
            select.dispatchEvent(new Event("change",{bubbles:true}));
          });
        }
      }
      for (const filter of document.querySelectorAll(".tag-filter")) register("タグ　"+filter.title,()=>filter.click());
    }
    unique(ctx.mainCommands($("#moreBtn")));
    for (const [name,run] of Object.entries(extra())) if (name!=="名前変更" || entries.length) register(name,run);
    for (const el of document.querySelectorAll(".toolbar button, #disconnectBtn, #homeBtn, #editPath, #resetFiltersBtn, #paneActions button, #newConnectionBtn, #recentRefreshBtn, #miniPlayBtn, #miniOpenBtn, #miniCloseBtn, #transferClearBtn")) {
      if (!el.hidden && !el.disabled && el.id!=="moreBtn" && !el.closest(".hidden,[hidden]"))
        register(el.getAttribute("aria-label") || el.title || el.textContent.trim(),()=>el.click());
    }
    for (const el of document.querySelectorAll("#favoriteList .favorite-open")) {
      register("お気に入りを開く　"+(el.dataset.favorite || el.title.replace("\n","　")),()=>el.click());
    }
    for (const item of data.searches) register("保存した検索　"+item.query+"　"+item.path,()=>searchAgain(item));
    register("キーボードショートカット",()=>$("#helpDialog").showModal());
    return registry;
  }
  function palette(value="") {
    if (document.querySelector("dialog[open]") || !nodes.viewer.classList.contains("hidden")) return;
    ctx.closeContextMenu();
    const dialog = element("dialog","organizer-dialog");
    dialog.id = "commandPalette";
    dialog.setAttribute("aria-label","操作を検索");
    const header = element("header");
    const field = element("input");
    field.type = "search";
    field.id = "commandFilter";
    field.setAttribute("role","combobox");
    field.setAttribute("aria-controls","commandOptions");
    field.setAttribute("aria-expanded","true");
    field.setAttribute("aria-autocomplete","list");
    field.placeholder = "操作を検索";
    field.setAttribute("aria-label",field.placeholder);
    field.value = value;
    header.append(icon("search"),field,button("","閉じる",()=>dialog.close()));
    const list = element("div","command-list");
    list.id = "commandOptions";
    list.setAttribute("role","listbox");
    list.setAttribute("aria-label","実行できる操作");
    const rows = [...commands()];
    let index = 0;
    const key = text=>text.normalize("NFKC").toLocaleLowerCase().replace(/\s/g,"");
    function select(i) {
      const options = [...list.querySelectorAll("button")];
      if (!options.length) return;
      index = (i+options.length)%options.length;
      for (const option of options) {
        option.classList.toggle("current",option===options[index]);
        option.setAttribute("aria-selected",String(option===options[index]));
      }
      field.setAttribute("aria-activedescendant",options[index].id);
      options[index].scrollIntoView({block:"nearest"});
    }
    function refresh() {
      list.replaceChildren();
      const q = key(field.value);
      const filtered = rows.filter(([name])=>key(name).includes(q));
      filtered.sort(([a],[b])=>Number(key(b)===q)-Number(key(a)===q) || key(a).indexOf(q)-key(b).indexOf(q));
      for (const [name,run] of filtered) {
        const option = button("",name,()=>{
          dialog.close();
          run();
        });
        option.id = "commandOption"+list.childElementCount;
        option.setAttribute("role","option");
        option.tabIndex = -1;
        list.append(option);
      }
      if (!filtered.length) {
        field.removeAttribute("aria-activedescendant");
        list.append(element("p","","現在の選択で使える操作がありません"));
      }
      select(0);
    }
    field.oninput = refresh;
    field.onkeydown = e=>{
      if (e.isComposing) return;
      if (e.key==="Enter") {e.preventDefault();list.querySelector("button.current")?.click();}
      if (["ArrowDown","ArrowUp"].includes(e.key)) {
        e.preventDefault(); select(index+(e.key==="ArrowDown"?1:-1));
      }
    };
    dialog.append(header,list);
    dialog.onclose = ()=>dialog.remove();
    document.body.append(dialog);
    dialog.showModal();
    refresh();
    field.focus();
  }
  window.addEventListener("keydown",e=>{
    if (!e.defaultPrevented && !e.isComposing && (e.ctrlKey || e.metaKey) && e.shiftKey && e.key.toLowerCase()==="p") {
      e.preventDefault();
      palette();
    }
  });
  void edit();
  return {actions,decorate,edit,isRemoteCurrent,isSaved,matches,palette,referencesChanged,remoteAction,renderRemote,syncFilters,
    bindCommands:map=>{extra=map;}};
}
