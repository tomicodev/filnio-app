// Keep the existing list order. Treat case and Unicode normalization variants
// as collisions even on a case-sensitive source (e.g. a NAS opened from macOS).
const nameKey = name => name.normalize("NFC").toLowerCase();
const utf8 = new TextEncoder();

function invalidName(name) {
  if (!name || name === "." || name === "..") return "名前を入力してください";
  if (/[\\/:*?"<>|\x00-\x1f]/.test(name)) return "使用できない文字があります";
  if (/[. ]$/.test(name)) return "末尾の空白やピリオドは使えません";
  if (/^(con|prn|aux|nul|com[1-9¹²³]|lpt[1-9¹²³]) *(?:\.|$)/i.test(name)) return "予約名は使えません";
  if (utf8.encode(name).length > 255) return "名前が長すぎます";
  return "";
}

export function planBatchRename(items, entries, options) {
  const { mode, start, digits, separator = "_", find = "", replacement = "" } = options;
  if (mode === "replace") {
    if (!find) return {error:"置き換える文字を入力してください"};
  } else {
    if (mode !== "prefix" && mode !== "suffix") return {error:"変更方法を選択してください"};
    if (!Number.isInteger(start) || start < 0 || start > 99999999) return {error:"開始番号は0～99999999の整数です"};
    if (!Number.isInteger(digits) || digits < 1 || digits > 8) return {error:"桁数は1～8の整数です"};
  }
  const taken = new Set(entries.map(e => nameKey(e.name)));
  const proposed = new Map();
  const rows = items.map((entry, index) => {
    const {name, type} = entry;
    const dot = type === "file" ? name.lastIndexOf(".") : -1;
    const base = dot > 0 ? name.slice(0,dot) : name;
    const extension = name.slice(base.length);
    let stem;
    if (mode === "replace") {
      // Literal replacements including user-supplied "$&" and "$1".
      stem = base.split(find).join(replacement);
    } else {
      const number = String(start + index).padStart(digits,"0");
      stem = mode === "prefix" ? number + separator + base : base + separator + number;
    }
    const nextName = stem + extension;
    const row = {entry,nextName,changed:nextName !== name,problem:""};
    if (!row.changed) return row;
    row.problem = stem ? invalidName(nextName) : "名前が空になります";
    const key = nameKey(nextName);
    if (!row.problem && taken.has(key)) row.problem = "同名の項目があります";
    if (!row.problem && proposed.has(key)) {
      row.problem = proposed.get(key).problem = "変更後の名前が重複します";
    }
    proposed.set(key,row);
    return row;
  });
  const conflicts = rows.filter(row => row.problem).length;
  const count = rows.filter(row => row.changed).length;
  const error = conflicts ? conflicts + "件の問題を解消してください" : count ? "" : "変更する項目がありません";
  return {rows,count,error};
}

// Re-read *all* siblings, including those hidden by search and type filters.
// Reuse the single-item move API and its existing identity-checked undo history.
export async function runBatchRename({plan,folder,api,stop,progress}) {
  if (plan.error || !plan.count) throw Error(plan.error || "変更する項目がありません");
  const fresh = await api("/api/local/list?" + new URLSearchParams({path:folder}),{cache:"no-store"});
  const byPath = new Map(fresh.entries.map(e => [e.path,e]));
  const occupied = new Set(fresh.entries.map(e => nameKey(e.name)));
  const changes = plan.rows.filter(row=>row.changed);
  for (const {entry,nextName} of changes) {
    const source = byPath.get(entry.path);
    if (!source || source.name !== entry.name || source.type !== entry.type ||
        source.size !== entry.size || source.modifiedAt !== entry.modifiedAt ||
        source.createdAt !== entry.createdAt || !entry.path.endsWith(entry.name)) {
      throw Error(entry.name + " が変更されています。一覧を確認してください。");
    }
    if (occupied.has(nameKey(nextName))) throw Error(nextName + " はすでに存在します。");
  }
  let completed = 0;
  for (const row of changes) {
    if (stop?.()) break;
    const {entry,nextName} = row;
    const to = entry.path.slice(0,-entry.name.length) + nextName;
    try {
      await api("/api/rename", {
        method:"POST",headers:{"Content-Type":"application/json"},
        body:JSON.stringify({side:"local",from:entry.path,to})
      });
    } catch (error) {
      throw Error(entry.name + "　" + error.message);
    }
    completed++;
    progress?.(row,completed);
  }
  return completed;
}

export function showBatchRename({items,current,api,refresh,toast}) {
  if (current.side !== "local" || items.length < 2 || document.querySelector("#batchRenameDialog")) return;
  const dialog = document.createElement("dialog");
  dialog.id = "batchRenameDialog";
  dialog.setAttribute("aria-labelledby","batchRenameHeading");
  dialog.innerHTML = `
    <header><h2 id="batchRenameHeading">一括で名前を変更</h2>
      <p>一覧の表示順に変更します。ファイルの拡張子は保持されます。</p>
    </header>
    <fieldset>
      <label>変更方法<select id="batchRenameMode">
        <option value="prefix">先頭に連番</option><option value="suffix">末尾に連番</option><option value="replace">文字を置換</option>
      </select></label>
      <div class="batch-sequence">
        <label>開始番号<input type="number" min="0" max="99999999" value="1" id="batchRenameStart"></label>
        <label>桁数<input type="number" min="1" max="8" value="2" id="batchRenameDigits"></label>
        <label>区切り<input type="text" maxlength="12" value="_" id="batchRenameSeparator"></label>
      </div>
      <div class="batch-replace" hidden>
        <label>検索する文字<input id="batchRenameFind" maxlength="255"></label>
        <label>置換後の文字<input id="batchRenameReplacement" maxlength="255" placeholder="空欄で削除"></label>
      </div>
    </fieldset>
    <div class="batch-preview" tabindex="0" aria-label="変更内容の確認">
      <table><thead><tr><th scope="col">変更前</th><th scope="col">変更後</th></tr></thead><tbody></tbody></table>
    </div>
    <footer>
      <div id="batchRenameStatus" role="status"></div>
      <button type="button" id="batchRenameCancel">キャンセル</button>
      <button type="button" class="primary" id="batchRenameApply">変更する</button>
    </footer>`;
  const el = selector => dialog.querySelector(selector);
  const mode = el("#batchRenameMode"), apply = el("#batchRenameApply"), cancel = el("#batchRenameCancel");
  const status = el("#batchRenameStatus"), fieldset = el("fieldset");
  let plan, running = false, stopping = false;
  const labels = new Map();
  function preview() {
    if (running) return;
    el(".batch-sequence").hidden = mode.value === "replace";
    el(".batch-replace").hidden = mode.value !== "replace";
    plan = planBatchRename(items,current.entries,{
      mode:mode.value,
      start:el("#batchRenameStart").valueAsNumber,
      digits:el("#batchRenameDigits").valueAsNumber,
      separator:el("#batchRenameSeparator").value,
      find:el("#batchRenameFind").value,
      replacement:el("#batchRenameReplacement").value
    });
    const table = el("tbody");
    const fragment = document.createDocumentFragment();
    labels.clear();
    for (const row of plan.rows || []) {
      const tr = document.createElement("tr");
      tr.insertCell().textContent = row.entry.name;
      const dest = tr.insertCell();
      dest.textContent = row.nextName;
      const label = document.createElement("small");
      label.textContent = row.problem || (row.changed ? "" : "変更なし");
      if (row.problem) tr.className = "batch-error";
      dest.append(label);
      labels.set(row,label);
      fragment.append(tr);
    }
    table.replaceChildren(fragment);
    status.classList.toggle("batch-error",Boolean(plan.error));
    status.textContent = plan.error || items.length + "件のうち" + plan.count + "件を変更";
    apply.disabled = Boolean(plan.error);
  }
  function requestStop(event) {
    if (!running) { dialog.close(); return; }
    event?.preventDefault();
    stopping = true;
    cancel.disabled = true;
    cancel.textContent = "停止中…";
  }
  apply.onclick = async () => {
    if (running || plan.error) return;
    running = apply.disabled = fieldset.disabled = true;
    cancel.textContent = "停止";
    status.textContent = "名前の重複を確認中…";
    let completed = 0, failure = "";
    try {
      await runBatchRename({plan,folder:current.path,api,stop:()=>stopping,progress:(row,count)=>{
        completed = count;
        labels.get(row).textContent = "変更済み";
        status.textContent = count + " / " + plan.count + " 件を変更";
      }});
    } catch (error) { failure = error.message; }
    running = false;
    if (completed === plan.count) {
      dialog.close();
      toast(completed + "件の名前を変更しました");
    } else {
      status.classList.toggle("batch-error",Boolean(failure));
      status.textContent = completed + "件変更済み。残り" + (plan.count-completed) + "件を中止しました。" + failure;
      cancel.textContent = "閉じる";
      cancel.disabled = false;
      apply.hidden = true;
      cancel.focus();
    }
    await refresh();
  };
  cancel.onclick = requestStop;
  dialog.addEventListener("cancel",requestStop);
  dialog.addEventListener("close",()=>dialog.remove(),{once:true});
  fieldset.addEventListener("input",preview);
  mode.addEventListener("change",preview);
  document.body.append(dialog);
  preview();
  dialog.showModal();
}
