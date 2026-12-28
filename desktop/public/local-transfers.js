const key = name=>name.normalize("NFC").toLowerCase();
const post = (api,url,data,signal)=>api(url,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(data),signal});
const message = (node,text)=>{node.textContent=text; return node;};
const line = (tag,text)=>message(document.createElement(tag),text);
const button = (text,action)=>{
  const control = line("button",text);
  control.type = "button";
  control.onclick = action;
  return control;
};

function panel(id,title,detail) {
  const dialog = document.createElement("dialog");
  dialog.className = "local-transfer-panel";
  dialog.id = id;
  dialog.setAttribute("aria-label",title);
  const body = document.createElement("section");
  const tools = document.createElement("div");
  const status = document.createElement("p");
  status.setAttribute("role","status");
  const footer = document.createElement("footer");
  const abort = new AbortController();
  const close = button("閉じる",()=>dialog.close());
  footer.append(close);
  dialog.append(line("h2",title),line("p",detail),tools,body,status,footer);
  dialog.addEventListener("close",()=>{ abort.abort();dialog.remove(); },{once:true});
  document.body.append(dialog);
  dialog.showModal();
  return {dialog,tools,body,status,footer,close,signal:abort.signal};
}

function proposeName(name,occupied) {
  const baseStart = Math.max(name.lastIndexOf("/"),name.lastIndexOf("\\"))+1;
  const dot = name.lastIndexOf(".")>baseStart ? name.lastIndexOf(".") : -1;
  const base = dot>0 ? name.slice(0,dot) : name;
  const extension = name.slice(base.length);
  for (let i=1;i<=10000;i++) {
    const proposed = base+" copy"+(i===1 ? "" : " "+i)+extension;
    if (!occupied.has(key(proposed))) {
      occupied.add(key(proposed));
      return proposed;
    }
  }
  throw Error("空いている名前がありません。");
}

export function planDestinations(items,entries) {
  const occupied = new Set(entries.map(e=>key(e.name)));
  const rows = items.map(item=>{
    const conflict = occupied.has(key(item.name));
    occupied.add(key(item.name));
    return {...item,conflict};
  });
  for (const row of rows) if (row.conflict) row.newName = proposeName(row.name,occupied);
  return rows;
}

async function chooseConflicts(rows,entries,destination) {
  const conflicts = rows.filter(row=>row.conflict);
  const {dialog,tools,body,status,footer,close} = panel("conflictDialog",
    "同じ名前の項目が"+conflicts.length+"件あります","送り先　"+destination+"　既存の項目は上書きしません。");
  close.textContent = "キャンセル";
  let result = null;
  const apply = button("決定",()=>{result = rows.filter(row=>!row.skip);dialog.close();});
  apply.id = "conflictApply";
  apply.className = "primary";
  footer.append(apply);
  const fields = [];
  for (const row of conflicts) {
    const group = document.createElement("div");
    const select = document.createElement("select");
    select.setAttribute("aria-label",row.name+" の処理");
    for (const [value,label] of [["skip","スキップ"],["both","両方残す"],["custom","名前を指定"]]) {
      select.add(new Option(label,value));
    }
    select.value = "both";
    const input = document.createElement("input");
    input.value = row.newName;
    input.setAttribute("aria-label",row.name+" の新しい名前");
    fields.push({row,select,input,initial:row.newName});
    select.onchange = input.oninput = validate;
    group.className = "local-conflict";
    group.append(line("strong",row.name),select,input);
    body.append(group);
  }
  function validate() {
    const occupied = new Set(entries.map(e=>key(e.name)));
    for (const row of rows) if (!row.conflict) occupied.add(key(row.name));
    let error = false;
    for (const {row,select,input,initial} of fields) {
      row.skip = select.value==="skip";
      input.disabled = select.value!=="custom";
      if (select.value==="both") input.value = initial;
      input.hidden = row.skip;
      if (row.skip) continue;
      row.newName = input.value;
      const invalid = !row.newName.trim() || /[\\/:*?"<>|\x00-\x1f]|[. ]$/.test(row.newName) ||
        occupied.has(key(row.newName));
      input.setAttribute("aria-invalid",String(invalid));
      error ||= invalid;
      occupied.add(key(row.newName));
    }
    const count = rows.filter(row=>!row.skip).length;
    status.textContent = error ? "重複や無効な文字のない名前を入力してください。" : count+"件を転送、"+(rows.length-count)+"件をスキップ";
    apply.disabled = error;
  }
  for (const [value,label] of [["skip","すべてスキップ"],["both","すべて別名で残す"]]) {
    tools.append(button(label,()=>{for (const field of fields) field.select.value = value;validate();}));
  }
  validate();
  return new Promise(resolve=>dialog.addEventListener("close",()=>resolve(result),{once:true}));
}

export async function prepareLocal(api,items,destination,move) {
  const {entries} = await api("/api/local/list?"+new URLSearchParams({path:destination}));
  const rows = planDestinations(items,entries);
  if (!rows.some(row=>row.conflict)) return rows;
  if (items.length>1) return chooseConflicts(rows,entries,destination);
  if (move) throw Error("同名の項目があります。「"+items[0].name+"」を確認してください。");
  return rows;
}

export function enqueueLocal(api,rows,destinationDir,move=false,sync=false) {
  const items = rows.map(({path,name,newName,stamp,relative})=>({from:path,name:newName || name,stamp,relative}));
  return post(api,"/api/local/transfer",{items,destinationDir,move,sync});
}

export function queueControls(top,job,jobs,api,toast) {
  const action = async type=>{
    try { await post(api,"/api/transfer/control",{jobId:job.id,action:type}); }
    catch (error) { toast(error.message,true); }
  };
  function add(text,title,type,disabled=false) {
    const control = button(text,()=>action(type));
    control.disabled = disabled;
    control.title = title;
    control.setAttribute("aria-label",title);
    control.dataset.queueAction = type;
    top.append(control);
  }
  if (job.status==="queued") {
    const count = [...jobs.values()].filter(entry=>entry.status==="queued").length;
    add("↑","待機順を上げる","up",job.queueIndex<=0);
    add("↓","待機順を下げる","down",job.queueIndex>=count-1);
  } else if (job.retryable) add("再試行","未完了の項目から再試行","retry");
}

const inspect = (api,folder,signal,mode="index")=>post(api,"/api/local/inspect",{folder,mode},signal);

export async function findDuplicates(api,folder,go) {
  const ui = panel("duplicateDialog","重複ファイルを探す",
    "配下の同じサイズのファイルを抽出します。内容の照合は端末内の候補のみです。");
  const {body,status,dialog,signal} = ui;
  async function scan(verify) {
    status.textContent = verify ? "内容を照合中…" : "サイズを確認中…";
    body.replaceChildren();
    check.disabled = true;
    try {
      const data = await inspect(api,folder,signal,verify ? "verify":"index");
      if (signal.aborted) return;
      let groups = data.groups;
      if (!verify) {
        const sizes = new Map();
        for (const file of data.files) {
          if (!sizes.has(file.size)) sizes.set(file.size,[]);
          sizes.get(file.size).push(file);
        }
        groups = [...sizes.values()].filter(group=>group.length>1);
      }
      for (const group of groups) {
        body.append(line("strong",(verify ? "内容一致" : "候補")+"　"+group.length+"件 · "+group[0].size.toLocaleString()+" B"));
        for (const file of group) {
          const reveal = button(file.relative,()=>{dialog.close();go(file.path.slice(0,-file.name.length));});
          reveal.title = "保存フォルダを開く";
          body.append(reveal);
        }
      }
      status.textContent = (verify ? "内容一致 " : "同じサイズ ")+groups.length+"組"+
        (data.ignored ? " ・クラウド等 "+data.ignored+"件は照合対象外":"")+
        (data.skipped ? " ・スキップ "+data.skipped+"件":"");
      check.disabled = !groups.length;
      check.hidden = verify;
    } catch (error) { status.textContent = error.message; }
  }
  const check = button("内容を照合",()=>scan(true));
  check.className = "primary";
  check.id = "duplicateVerify";
  ui.footer.append(check);
  await scan(false);
}

export function compareTrees(left,right) {
  const remote = new Map(right.map(file=>[file.relative,file]));
  const occupied = new Set([...left,...right].map(e=>key(e.relative)));
  const rows = [];
  for (const file of left) {
    const match = remote.get(file.relative);
    remote.delete(file.relative);
    if (!match) rows.push({...file,action:"新規"});
    else if (match.size!==file.size || Math.trunc(match.modified)!==Math.trunc(file.modified)) {
      const prefix = file.relative.slice(0,-file.name.length);
      const relative = proposeName(file.relative,occupied);
      rows.push({...file,action:"変更",relative,newName:relative.slice(prefix.length),before:file.relative});
    }
  }
  for (const file of remote.values()) rows.push({...file,action:"転送先のみ"});
  return rows;
}

export async function compareFolders(api,folder,destination,current,toast) {
  const ui = panel("syncDialog","差分を確認して片方向にコピー",
    "元　"+folder+"\n先　"+destination+"\nサイズと更新日時で比較。変更分は別名で残します。削除や上書きは行いません。");
  const {body,status,dialog,signal} = ui;
  status.textContent = "両方のフォルダを比較中…";
  try {
    const [from,to] = await Promise.all([inspect(api,folder,signal),inspect(api,destination,signal)]);
    if (signal.aborted) return;
    const source = from.root.replaceAll("\\","/").toLowerCase().replace(/\/?$/,"/");
    const target = to.root.replaceAll("\\","/").toLowerCase().replace(/\/?$/,"/");
    if (source.startsWith(target) || target.startsWith(source)) throw Error("親子関係にない別々のフォルダを選択してください。");
    const rows = compareTrees(from.files,to.files);
    const fields = [];
    const chosen = ()=>fields.filter(field=>field.input.checked).map(field=>field.row);
    const apply = button("選択分をコピー",async()=>{
      if (!current()) return message(status,"場所が変更されました。再度比較してください。");
      apply.disabled = true;
      try {
        await enqueueLocal(api,chosen(),to.root,false,true);
        dialog.close();
        toast("選択した差分を転送に追加しました");
      } catch (error) { status.textContent = error.message;apply.disabled = false; }
    });
    apply.className = "primary";
    apply.id = "syncApply";
    ui.footer.append(apply);
    function update() {
      const count = chosen().length;
      apply.disabled = !count;
      const skipped = from.skipped + to.skipped;
      status.textContent = (rows.length ? "差分 "+rows.length+"件・選択 "+count+"件" : "差分なし") +
        (skipped ? " ・比較対象外 "+skipped+"件":"");
    }
    for (const row of rows) {
      const label = document.createElement("label");
      const input = document.createElement("input");
      input.type = "checkbox";
      input.disabled = row.action==="転送先のみ";
      input.checked = row.action==="新規";
      input.onchange = update;
      if (!input.disabled) fields.push({input,row});
      label.append(input,line("strong",row.action),line("span",(row.before ? row.before+" → ":"")+row.relative));
      body.append(label);
    }
    update();
    if (fields.length) {
      ui.tools.append(button("すべて選択",()=>{for(const field of fields) field.input.checked=true;update();}),
        button("選択を解除",()=>{for(const field of fields) field.input.checked=false;update();}));
    }
  } catch (error) { status.textContent = error.message; }
}
