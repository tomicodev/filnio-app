import assert from "node:assert/strict";
import fs from "node:fs/promises";
import path from "node:path";

// Called from accept-packaged.mjs before the provider mocks are installed.
export async function acceptOrganize({evaluate, wait, capture, downloads, button, home}) {
  assert.equal(path.resolve(downloads), path.resolve(home, "Downloads"));
  const root = path.join(downloads, "Studio sessions");
  const dayOne = path.join(root, "Recordings", "Day 1");
  const dayTwo = path.join(root, "Recordings", "Day 2");
  await fs.mkdir(root);
  await fs.mkdir(path.join(root, "Recordings"));
  for (const day of [dayOne, dayTwo]) {
    await fs.mkdir(day);
    await fs.writeFile(path.join(day, "Sunrise.txt"), path.basename(day));
  }
  // A content-only match must not appear in a filename search.
  await fs.writeFile(path.join(root,"Notes.txt"), "Sunrise");
  const originals = {"Take_A.txt":"first", "Take_B.md":"second", "01_Take_A.txt":"existing"};
  for (const [name, text] of Object.entries(originals)) await fs.writeFile(path.join(dayTwo,name), text);

  const el = selector => "document.querySelector(" + JSON.stringify(selector) + ")";
  const row = name => el('#fileRows .file-entry[title="' + name + '"]');
  const click = selector => evaluate(el(selector) + ".click()");
  const until = (expression, label) => wait(() => evaluate("Boolean(" + expression + ")"), label);
  const setValue = (selector, value) => evaluate(`(() => {
    const input = ${el(selector)};
    input.value = ${JSON.stringify(value)};
    input.dispatchEvent(new Event("input", {bubbles:true}));
  })()`);
  async function goDownloads() {
    await click("#homeBtn");
    await evaluate(button + ".click()");
    await until(el("#pathInput") + ".value.endsWith('Downloads') && " + row("Studio sessions"), "Downloads with organizing fixture");
  }
  await goDownloads();
  await evaluate(row("Studio sessions") + ".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  await until(row("Notes.txt"), "search parent");
  await setValue("#searchInput","Sunrise");
  assert.equal(await evaluate(el("#fileRows .file-entry") + " === null"), true, "current folder filter excludes descendants");
  await click("#deepSearchBtn");
  await until(el("#deepSearchDialog") + "?.open", "recursive search dialog");
  assert.equal(await evaluate(el("#deepSearchInput") + ".value"), "Sunrise");
  const results = "[...document.querySelectorAll('#deepSearchResults .deep-result')]";
  const idle = el("#deepSearchResults") + ".getAttribute('aria-busy') === 'false'";
  await until(idle, "finish recursive search");
  const captions = await evaluate(results + ".map(item=>item.textContent)");
  assert.equal(captions.length, 2);
  for (const day of ["Day 1","Day 2"]) {
    assert(captions.some(s => s.includes(day) && s.includes("Sunrise.txt")), "missing containing folder " + day);
  }
  await capture("#deepSearchDialog","subfolder-search.png");
  await click("#deepSearchHere");
  await until(idle, "finish current-directory search");
  assert.equal(await evaluate(results + ".length"), 0);
  // Stop in the same task so even a tiny local folder cannot finish first.
  await evaluate(el("#deepSearchTree") + ".click();" + el("#deepSearchStop") + ".click()");
  assert(await evaluate(el("#deepSearchStatus") + ".textContent.includes('中止')"));
  await click("#deepSearchTree");
  await until(idle, "restart recursive search");
  assert.equal(await evaluate(results + ".length"), 2);
  await evaluate(results + ".find(item=>item.textContent.includes('Day 2')).querySelector('.deep-reveal').click()");
  await until(`${el("#pathInput")}.value.endsWith("Day 2") && ${row("Sunrise.txt")}?.getAttribute("aria-pressed")==="true"`, "reveal and select the requested hit");
  assert.equal(await evaluate(el("#searchInput") + ".value"), "");
  assert.equal(await evaluate("document.querySelectorAll('#fileRows .selected').length"), 1);
  assert(await evaluate("!document.querySelector('#deepSearchDialog[open]')"));
  console.log("PASS current-folder filter, recursive name search, stop, restart, disambiguation and reveal");

  // Reverse click order to ensure numbering follows visual order, not selection order.
  await evaluate(`(() => {
    const a = ${row("Take_A.txt")}, b = ${row("Take_B.md")};
    b.click();
    a.dispatchEvent(new MouseEvent("click",{bubbles:true,${process.platform === "darwin" ? "metaKey" : "ctrlKey"}:true}));
    a.dispatchEvent(new MouseEvent("contextmenu",{bubbles:true,clientX:320,clientY:180}));
  })()`);
  assert.equal(await evaluate("document.querySelectorAll('#fileRows .selected').length"), 2);
  const action = "[...document.querySelectorAll('#contextMenu button')].find(item=>item.textContent.includes('一括で名前を変更'))";
  assert(await evaluate("Boolean(" + action + ")"), "batch rename action");
  await evaluate(action + ".click()");
  await until(el("#batchRenameDialog") + "?.open", "batch rename preview");
  const proposed = () => evaluate("[...document.querySelectorAll('#batchRenameDialog tbody tr')].map(r=>r.cells[1].firstChild.textContent)");
  assert.deepEqual(await proposed(), ["01_Take_A.txt", "02_Take_B.md"]);
  assert(await evaluate(el("#batchRenameApply") + ".disabled"), "collision must block entire batch");
  await capture("#batchRenameDialog","batch-rename-conflict.png");
  await setValue("#batchRenameMode","suffix");
  await setValue("#batchRenameStart","7");
  await setValue("#batchRenameDigits","3");
  assert.deepEqual(await proposed(), ["Take_A_007.txt", "Take_B_008.md"]);
  await setValue("#batchRenameMode","replace");
  await setValue("#batchRenameFind","Take");
  await setValue("#batchRenameReplacement","Scene");
  assert.deepEqual(await proposed(), ["Scene_A.txt","Scene_B.md"]);
  assert(await evaluate("!" + el("#batchRenameApply") + ".disabled"));
  for (const [name,text] of Object.entries(originals)) assert.equal(await fs.readFile(path.join(dayTwo,name),"utf8"),text);
  await capture("#batchRenameDialog","batch-rename-preview.png");
  await click("#batchRenameApply");
  await until(`!document.querySelector("#batchRenameDialog[open]") && ${row("Scene_A.txt")} && ${row("Scene_B.md")}`, "successful rename reflected in list");
  const names = (await fs.readdir(dayTwo)).filter(name=>!name.startsWith(".")).sort();
  assert.deepEqual(names, ["01_Take_A.txt","Scene_A.txt","Scene_B.md","Sunrise.txt"]);
  for (const [name,text] of Object.entries(originals)) {
    assert.equal(await fs.readFile(path.join(dayTwo,name.replace(/^Take/,"Scene")),"utf8"), text);
  }
  await goDownloads();
  assert.equal(await evaluate("document.querySelectorAll('#fileRows .selected').length"), 0);
  assert.equal(await evaluate(el("#searchInput") + ".value"), "");
  assert.equal(await evaluate(el("#typeFilter") + ".value"), "all");
  console.log("PASS batch rename collision, displayed order, sequence options, preview and on-disk replacement");
}
