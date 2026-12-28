// Launch a candidate with a disposable profile and exercise its actual renderer.
import {acceptPanes} from "./accept-panes.mjs";
import {acceptViews} from "./test-views.mjs";
import {acceptLibrary} from "./accept-library.mjs";
import {acceptOrganize} from "./accept-organize.mjs";
import assert from "node:assert/strict";
import { spawn, execFileSync } from "node:child_process";
import fs from "node:fs/promises";
import path from "node:path";
import os from "node:os";
import { setTimeout as delay } from "node:timers/promises";

const [binary, evidence, architecture] = process.argv.slice(2);
if (!binary || !evidence) throw Error("Usage: node accept-packaged.mjs <executable> <evidence-directory>");
const home = await fs.mkdtemp(path.join(os.tmpdir(), "filnio-candidate-"));
const profile = path.join(home, "profile");
const downloads = path.join(home, "Downloads");
await fs.mkdir(downloads);
if (process.platform === "darwin") {
  const drive = path.join(home,"Library","CloudStorage","GoogleDrive-QA");
  await fs.mkdir(drive,{recursive:true});
  await fs.writeFile(path.join(drive,"Shared.txt"),"provider-owned fixture");
}
if (process.env.FILNIO_QA_NAS === "1") {
  await fs.mkdir(path.join(home,".filnio"),{mode:0o700});
  await fs.copyFile(path.join(os.homedir(),".filnio","managed-storage.json"),path.join(home,".filnio","managed-storage.json"));
}
await fs.mkdir(evidence, {recursive:true});
await fs.writeFile(path.join(downloads, "Storyboard.txt"), "Scene 01 — Morning light\nScene 02 — Into the city\n");
await fs.mkdir(path.join(downloads, "Footage"));
for (const name of ["Archive A.zip","Archive B.zip"]) {
  execFileSync("tar",["-cf",path.join(downloads,name),"--format","zip","-C",downloads,"Storyboard.txt"]);
}
const office = path.join(home,"office-fixture");
await fs.mkdir(path.join(office,"word"),{recursive:true});
await fs.writeFile(path.join(office,"word","document.xml"),'<w:document xmlns:w="urn:word"><w:body><w:p><w:r><w:t>Editorial review</w:t></w:r></w:p></w:body></w:document>');
execFileSync("tar",["-cf",path.join(downloads,"Z1.docx"),"--format","zip","-C",office,"word/document.xml"]);
await fs.writeFile(path.join(downloads,"Z2.unknown"),Buffer.from([0,255,18,171]));
await fs.writeFile(path.join(downloads,"Z3.empty"),"");
await fs.writeFile(path.join(downloads,"Z4.notes"),"テキスト形式を判定");
async function packagedDocument(name, members) {
  for (const [member,text] of Object.entries(members)) {
    const file=path.join(office,member);
    await fs.mkdir(path.dirname(file),{recursive:true});
    await fs.writeFile(file,text);
  }
  execFileSync("tar",["-cf",path.join(downloads,name),"--format","zip","-C",office,...Object.keys(members)]);
}
await packagedDocument("Z5.xlsx",{"xl/worksheets/sheet1.xml":'<worksheet><row><c t="s"><v>0</v></c><c><v>2026</v></c></row></worksheet>',"xl/sharedStrings.xml":"<sst><si><t>Budget</t></si></sst>"});
await packagedDocument("Z6.pptx",{"ppt/slides/slide1.xml":"<slide><p><t>Opening scene</t></p></slide>"});
await packagedDocument("Z7.odt",{"content.xml":"<document><p>OpenDocument preview</p></document>"});
if (process.env.FILNIO_QA_VIDEO) await fs.copyFile(process.env.FILNIO_QA_VIDEO, path.join(downloads,"Color bars.mkv"));
if (architecture && (architecture !== "x86_64" || process.platform !== "darwin")) throw Error("Unsupported test architecture");
const child = spawn(architecture ? "/usr/bin/arch" : binary, [...(architecture ? ["-x86_64",binary] : []),...(process.env.FILNIO_QA_SOURCE ? [process.env.FILNIO_QA_SOURCE] : []),"--user-data-dir=" + profile, "--remote-debugging-address=127.0.0.1", "--remote-debugging-port=0"], {
  env:{...process.env, HOME:home, USERPROFILE:home}, stdio:"ignore"
});
let socket, seq = 0;
const pending = new Map();
function call(method, params = {}) {
  const id = ++seq;
  return new Promise((resolve,reject) => {
    const timer = setTimeout(() => { pending.delete(id); reject(Error("Renderer timeout: " + method)); }, 10000);
    pending.set(id, {resolve: v => { clearTimeout(timer); resolve(v); }, reject:e => { clearTimeout(timer); reject(e); }});
    socket.send(JSON.stringify({id,method,params}));
  });
}
async function wait(fn, description) {
  const until = Date.now() + 50000;
  do { try { const result = await fn(); if(result) return result; } catch {} await delay(200); } while(Date.now()<until);
  throw Error("Timed out: " + description);
}
async function evaluate(expression) {
  const result = await call("Runtime.evaluate",{expression,returnByValue:true,awaitPromise:true});
  if(result.exceptionDetails) throw Error("Renderer expression failed: " + (result.exceptionDetails.exception?.description || result.exceptionDetails.text));
  return result.result.value;
}
async function capture(selector, filename) {
  const rect = await evaluate("JSON.stringify(document.querySelector(" + JSON.stringify(selector) + ").getBoundingClientRect().toJSON())");
  const {x,y,width,height}=JSON.parse(rect);
  const result = await call("Page.captureScreenshot", {format:"png",clip:{x,y,width,height,scale:1}});
  await fs.writeFile(path.join(evidence,filename),Buffer.from(result.data,"base64"));
  if (filename.startsWith("list-")) {
    const bottom = await evaluate("document.querySelectorAll('#fileRows .file-entry')[2].getBoundingClientRect().bottom");
    const detail = await call("Page.captureScreenshot", {format:"png",clip:{x,y,width,height:bottom-y,scale:1}});
    await fs.writeFile(path.join(evidence,"detail-"+filename),Buffer.from(detail.data,"base64"));
  }
}
try {
  const port = await wait(async () => (await fs.readFile(path.join(profile,"DevToolsActivePort"),"utf8")).split(/\r?\n/)[0],"isolated application startup");
  const page = await wait(async () => (await (await fetch("http://127.0.0.1:"+port+"/json/list", {signal:AbortSignal.timeout(2500)})).json())
    .find(t => t.type==="page" && t.url.startsWith("http://127.0.0.1:")),"FILNIO window");
  socket = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((ok,fail)=>{socket.onopen=ok;socket.onerror=fail;});
  socket.onmessage=event=>{
    const msg=JSON.parse(event.data), req=pending.get(msg.id);
    if(req){pending.delete(msg.id);if(msg.error)req.reject(Error(msg.error.message));else req.resolve(msg.result);}
  };
  if (process.platform === "darwin") {
    await wait(()=>evaluate("fetch('/api/locations').then(r=>r.json()).then(x=>x.locations.some(l=>l.label==='Google Drive QA'))"),"Google Drive location");
    const providerPath = path.join(home,"Library","CloudStorage","GoogleDrive-QA");
    const listUrl = "/api/local/list?" + new URLSearchParams({path:providerPath});
    assert(await evaluate("fetch("+JSON.stringify(listUrl)+").then(r=>r.json()).then(x=>x.entries.some(e=>e.name==='Shared.txt' && e.providerManaged && e.providerState==='resident' && e.addedAt && !e.cloud))"));
    if (process.env.FILNIO_QA_NAS === "1") {
      await wait(()=>evaluate("!document.querySelector('#managedStorage').classList.contains('hidden') && document.querySelector('#managedStorage button')?.disabled===false"),"configured NAS drive in packaged renderer");
      assert(await evaluate("fetch('/api/storage').then(r=>r.json()).then(s=>s.available && s.canSetupMac && s.cacheLimit>0)"));
    }
    console.log("PASS provider-owned Google Drive location and NAS card when configured");
  }
  const button="[...document.querySelectorAll('#locationList button')].find(b=>b.textContent.includes('ダウンロード'))";
  await wait(()=>evaluate("Boolean("+button+")"),"Downloads sidebar item");
  await capture("body","library.png");
  await evaluate(button+".click()");
  const entry="document.querySelector('#fileRows [title=\"Storyboard.txt\"]')";
  await wait(()=>evaluate("Boolean("+entry+")"),"test file listing");
  assert.equal(await evaluate("document.querySelector('#fileRows .file-entry.directory .size').textContent"),"—");
  for (const [name,kind] of [["Archive A.zip","archive"],["Z5.xlsx","sheet"],["Z6.pptx","slides"],["Storyboard.txt","text"]]) {
    const selector = '#fileRows [title="'+name+'"] .format-glyph[data-kind="'+kind+'"] use';
    assert(await evaluate("Boolean(document.querySelector("+JSON.stringify(selector)+"))"),name);
  }
  const isMac = process.platform === "darwin";
  const modifier = isMac ? 4 : 2;
  const visibleMarks = "[...document.querySelectorAll('#fileRows .selection-check')].filter(s=>s.getClientRects().length).length";
  async function checkSelection(count, label) {
    assert.equal(await evaluate("document.querySelectorAll('#fileRows .selected[aria-pressed=true]').length"),count,label);
    assert.equal(await evaluate(visibleMarks),count>1?count:0,label+" check marks");
  }
  await checkSelection(0,"fresh list");
  await evaluate("document.querySelector('#favoriteToggle').click()");
  await wait(()=>evaluate("document.querySelector('#favoriteList [aria-current=location]') && document.querySelector('#favoriteToggle').getAttribute('aria-pressed')==='true'"),"favorite saved");
  await evaluate("document.querySelector('#favoriteToggle').click()");
  await wait(()=>evaluate("document.querySelector('#favoriteList .favorite-hint') && document.querySelector('#favoriteToggle').getAttribute('aria-pressed')==='false'"),"favorite removed");
  const testFolder="document.querySelector('#fileRows [title=Footage]')";
  await evaluate("(()=>{const row="+testFolder+",dataTransfer=new DataTransfer();row.dispatchEvent(new DragEvent('dragstart',{bubbles:true,dataTransfer}));document.querySelector('#favoriteList').dispatchEvent(new DragEvent('drop',{bubbles:true,dataTransfer}));row.dispatchEvent(new DragEvent('dragend',{bubbles:true,dataTransfer}));})()");
  await wait(()=>evaluate("document.querySelector('.favorite-open strong')?.textContent==='Footage'"),"drag folder into favorites");
  await evaluate("document.querySelector('#favoriteToggle').click()");
  await wait(()=>evaluate("document.querySelectorAll('.favorite-open').length===2"),"second favorite");
  await evaluate("document.querySelector('.favorite-open').dispatchEvent(new KeyboardEvent('keydown',{altKey:true,key:'ArrowDown',bubbles:true}))");
  await wait(()=>evaluate("document.querySelectorAll('.favorite-open strong')[1]?.textContent==='Footage'"),"favorite reorder");
  assert.deepEqual(JSON.parse(await fs.readFile(path.join(home,".filnio","favorites.json"),"utf8")),[downloads,path.join(downloads,"Footage")]);
  await evaluate("document.querySelector('#favoriteToggle').click()");
  await wait(()=>evaluate("document.querySelectorAll('.favorite-open').length===1"),"unpin current");
  await evaluate("document.querySelector('.favorite-remove').click()");
  await wait(()=>evaluate("!document.querySelector('.favorite-open')"),"remove favorite without deleting folder");
  assert((await fs.stat(path.join(downloads,"Footage"))).isDirectory());
  const firstArchive="document.querySelector('#fileRows [title=\"Archive A.zip\"]')";
  const addSelection=".dispatchEvent(new MouseEvent('click',{bubbles:true,"+(isMac?"metaKey":"ctrlKey")+":true}))";
  for (const mode of ["list","grid"]) {
    if(mode==="grid") await evaluate("document.querySelector('#viewToggleBtn').click()");
    const rect = await evaluate("(()=>{const r="+testFolder+".getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()");
    await call("Input.dispatchMouseEvent",{type:"mouseMoved",...rect});
    await checkSelection(0,mode+" hover");
    for(const type of ["mousePressed","mouseReleased"]) await call("Input.dispatchMouseEvent",{type,button:"left",clickCount:1,...rect});
    await checkSelection(1,mode+" pointer");
    await capture("#browser",mode+"-single.png");
    await evaluate(firstArchive+addSelection);
    await checkSelection(2,mode+" additive");
    await capture("#browser",mode+"-multiple.png");
    await evaluate(firstArchive+".querySelector('.selection-check').click()");
    await checkSelection(1,mode+" remove mark");
    await evaluate("document.querySelector('#fileRows').click()");
    await checkSelection(0,mode+" empty area");
  }
  await evaluate("document.querySelector('#viewToggleBtn').click()");
  await evaluate(testFolder+".click();"+firstArchive+addSelection);
  await evaluate(testFolder+".dispatchEvent(new MouseEvent('auxclick',{bubbles:true,button:1}))");
  await wait(()=>evaluate("document.querySelector('#viewTitle').textContent==='Footage' && document.querySelectorAll('#folderTabs [role=tab]').length===2"),"open folder in new tab");
  await evaluate("document.querySelector('#folderTabs [aria-label=現在のタブを閉じる]').click()");
  await checkSelection(2,"restore tab selection");
  await evaluate(testFolder+".click();"+testFolder+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  await wait(()=>evaluate("document.querySelector('#viewTitle').textContent==='Footage'"),"open subfolder");
  await evaluate("document.querySelector('#backBtn').click()");
  await wait(()=>evaluate("!!"+testFolder),"back to list");
  await checkSelection(1,"return to selected folder");
  console.log("PASS favorites, list/grid hover and single/multiple selection, middle-click tab, back restores selection");
  async function key(name, code, modifiers=0) {
    const keycode = {Enter:13,Escape:27,Home:36,ArrowDown:40,F2:113}[code] || (code.startsWith("Key") ? code.charCodeAt(3) : 0);
    const params={key:name,code,modifiers,windowsVirtualKeyCode:keycode,nativeVirtualKeyCode:keycode};
    await call("Input.dispatchKeyEvent",{...params,type:"keyDown"});
    await call("Input.dispatchKeyEvent",{...params,type:"keyUp"});
  }
  await evaluate(entry+".focus();"+entry+".click()");
  await key("t","KeyT",modifier);
  await wait(()=>evaluate("document.querySelectorAll('#folderTabs [role=tab]').length===2"),"new tab");
  await key("Tab","Tab",2);
  await wait(()=>evaluate("document.querySelector('#folderTabs [role=tab]').getAttribute('aria-selected')==='true'"),"switch tab");
  await key("w","KeyW",modifier);
  await wait(()=>evaluate("document.querySelector('#folderTabs').hidden"),"close tab");
  await wait(()=>evaluate("!!"+entry),"previous folder after closing tab");
  await evaluate(entry+".click();"+entry+".focus()");
  await key("f","KeyF",modifier);
  assert(await evaluate("document.activeElement===document.querySelector('#searchInput')"));
  await evaluate(entry+".focus()");
  await key(isMac ? "Enter" : "F2",isMac ? "Enter" : "F2");
  await wait(()=>evaluate("!!document.querySelector('.inline-rename')"),"rename shortcut");
  await evaluate("document.querySelector('.inline-rename').value='Storyboard edited.txt'");
  // The filesystem changes before loadPane replaces the rows and clears the
  // selection. Complete each round-trip before dispatching the next shortcut.
  async function waitForRename(name, previous) {
    const row = file => JSON.stringify('#fileRows .file-entry[title="' + file + '"]');
    await wait(async () => {
      const file = await fs.stat(path.join(downloads, name));
      return file.isFile() && evaluate(
        "!!document.querySelector(" + row(name) + ") && !document.querySelector(" + row(previous) + ")"
      );
    }, "file and listing updated to " + name);
  }
  await key("Enter","Enter");
  await waitForRename("Storyboard edited.txt", "Storyboard.txt");
  await key("z","KeyZ",modifier);
  await waitForRename("Storyboard.txt", "Storyboard edited.txt");
  await key(isMac?"Z":"y",isMac?"KeyZ":"KeyY",modifier|(isMac?8:0));
  await waitForRename("Storyboard edited.txt", "Storyboard.txt");
  await key("z","KeyZ",modifier);
  await waitForRename("Storyboard.txt", "Storyboard edited.txt");
  await evaluate(entry+".focus()");
  await key("Home","Home");
  await key("ArrowDown","ArrowDown",8);
  assert(await evaluate("document.querySelector('#statusbar').textContent.includes('2件選択') && !document.querySelector('#selectionBar, #workTray, .preview-actions')"));
  assert.equal(await evaluate("document.querySelectorAll('.file-entry.selected[aria-pressed=true]').length"),2);
  assert(await evaluate("[...document.querySelectorAll('.file-entry.selected .selection-check')].every(e=>getComputedStyle(e).display!=='none')"));
  await capture("#workspace","selection.png");
  await key("ArrowUp","ArrowUp",8);
  await checkSelection(1,"shrink range");
  await key("Escape","Escape");
  await checkSelection(0,"escape clears range");
  await key("N","KeyN",modifier|8);
  await wait(()=>evaluate("document.querySelector('#textDialog').open"),"new folder shortcut");
  await key("Escape","Escape");
  const ownDrop=path.join(home,"Dropped.txt");
  await fs.writeFile(ownDrop,"dropped fixture");
  await evaluate("const fixtureInput=document.createElement('input');fixtureInput.id='qaFileInput';fixtureInput.type='file';fixtureInput.hidden=true;document.body.append(fixtureInput)");
  const {root} = await call("DOM.getDocument");
  const {nodeId} = await call("DOM.querySelector",{nodeId:root.nodeId,selector:"#qaFileInput"});
  await call("DOM.setFileInputFiles",{nodeId,files:[ownDrop]});
  const dragFolder = "document.querySelector('#fileRows .file-entry.directory[title=Footage]')";
  await evaluate("const dt=new DataTransfer();dt.items.add(document.querySelector('#qaFileInput').files[0]);"+dragFolder+".dispatchEvent(new DragEvent('dragover',{bubbles:true,cancelable:true,dataTransfer:dt}));");
  assert(await evaluate(dragFolder+".classList.contains('drop-target') && document.querySelector('#dropOverlayText').textContent.includes('Footage にコピー')"));
  await capture("body","drop-target.png");
  await evaluate(dragFolder+".dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer:dt}));");
  await wait(async()=>await fs.readFile(path.join(downloads,"Footage","Dropped.txt"),"utf8")==="dropped fixture","copy to highlighted folder");
  assert.equal(await fs.stat(path.join(downloads,"Dropped.txt")).catch(()=>null),null);
  await wait(()=>evaluate("!document.querySelector('.drop-target') && document.querySelector('#dropOverlay').classList.contains('hidden')"),"cleared drop feedback");
  const folderRow = "document.querySelector('#fileRows [title=Footage]').closest('.file-entry')";
  await wait(()=>evaluate("!!"+folderRow),"folder drop target");
  await evaluate("const fileRow="+entry+".closest('.file-entry');fileRow.click();const transfer=new DataTransfer();fileRow.dispatchEvent(new DragEvent('dragstart',{bubbles:true,dataTransfer:transfer}));"+folderRow+
    ".dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer:transfer,"+(isMac?"altKey":"ctrlKey")+":true}));");
  await wait(async()=>await fs.readFile(path.join(downloads,"Footage","Storyboard.txt"),"utf8")===(await fs.readFile(path.join(downloads,"Storyboard.txt"),"utf8")),"modifier drag copy");
  await evaluate(folderRow+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  await wait(()=>evaluate("document.querySelector('#pathInput').value.endsWith('Footage')"),"folder navigation");
  await evaluate("document.querySelector('#fileRows').dispatchEvent(new WheelEvent('wheel',{bubbles:true,cancelable:true,deltaX:-105,deltaY:0}))");
  await wait(()=>evaluate("document.querySelector('#pathInput').value.endsWith('Downloads')"),"swipe back");
  assert(await evaluate("document.querySelector('#fileRows').dispatchEvent(new WheelEvent('wheel',{bubbles:true,cancelable:true,deltaX:6,deltaY:12}))"));
  const originalSize=await evaluate("Number(document.querySelector('#appearanceRow').value)");
  await evaluate("for(let i=0;i<4;i++) document.querySelector('#fileRows').dispatchEvent(new WheelEvent('wheel',{bubbles:true,cancelable:true,deltaY:-2,ctrlKey:true}))");
  assert(await evaluate("Number(document.querySelector('#appearanceRow').value)")>originalSize);
  console.log("PASS tabs, keyboard search, range selection, folder creation, rename undo/redo, native inbound drop, drag copy, horizontal gesture and pinch");
  await evaluate("document.querySelector('#appearanceBtn').click()");
  await wait(()=>evaluate("document.querySelector('#appearancePanel').matches(':popover-open')"),"display controls");
  await evaluate("const slider=document.querySelector('#appearanceRow');slider.value=64;slider.dispatchEvent(new Event('input'));slider.dispatchEvent(new Event('change'));");
  await wait(()=>evaluate("fetch('/api/appearance').then(r=>r.json()).then(p=>p.row === 64)"),"saved row height");
  assert.equal(await evaluate("getComputedStyle(document.querySelector('#fileRows .file-entry')).height"),"64px");
  await capture("#appearancePanel","appearance.png");
  await evaluate("document.querySelector('#appearanceBtn').click()");
  const archiveA = "document.querySelector('#fileRows [title=\"Archive A.zip\"]')";
  const archiveB = "document.querySelector('#fileRows [title=\"Archive B.zip\"]')";
  await evaluate(archiveA+".click();"+archiveB+".dispatchEvent(new MouseEvent('click',{bubbles:true,ctrlKey:true}));"+archiveB+".dispatchEvent(new MouseEvent('contextmenu',{bubbles:true,clientX:300,clientY:220}));");
  assert.equal(await evaluate("document.querySelectorAll('#fileRows [aria-pressed=true]').length"),2);
  await capture("body","context-selection.png");
  await evaluate("[...document.querySelectorAll('#contextMenu button')].find(b=>b.textContent.includes('一括展開')).click()");
  await wait(()=>evaluate("document.querySelector('#infoDialog').open && document.querySelector('#infoBody').textContent.includes('Archive B')"),"batch extraction");
  for (const folder of ["Archive A","Archive B"]) assert.match(await fs.readFile(path.join(downloads,folder,"Storyboard.txt"),"utf8"),/Morning light/);
  await evaluate("document.querySelector('#infoDialog').close()");
  async function rightClick(selector) {
    const {x,y}=await evaluate("(()=>{const el=document.querySelector("+JSON.stringify(selector)+");el.scrollIntoView({block:'nearest'});const r=el.getBoundingClientRect();return {x:r.left+r.width/2,y:r.top+r.height/2};})()");
    for (const type of ["mousePressed","mouseReleased"]) await call("Input.dispatchMouseEvent",{type,x,y,button:"right",clickCount:1});
  }
  await rightClick('#fileRows [title="Storyboard.txt"]');
  assert.equal(await evaluate("document.querySelector('#fileRows [aria-pressed=true]').title"),"Storyboard.txt");
  await evaluate("[...document.querySelectorAll('#contextMenu button')].find(b=>b.textContent.endsWith('コピー') && !b.textContent.includes('パス')).click()");
  await evaluate("document.querySelector('#fileRows').dispatchEvent(new MouseEvent('contextmenu',{bubbles:true,cancelable:true,clientX:340,clientY:260}))");
  assert(await evaluate("document.querySelector('#contextMenu').textContent.includes('新規フォルダ') && document.querySelector('#contextMenu').textContent.includes('ここに貼り付け')"));
  await evaluate("[...document.querySelectorAll('#contextMenu button')].find(b=>b.textContent.includes('ここに貼り付け')).click()");
  await wait(async()=> (await fs.readdir(downloads)).filter(name=>name.startsWith("Storyboard") && name.endsWith(".txt")).length===2,"background-menu paste");
  await wait(()=>evaluate("!document.querySelector('#contextMenu:not(.hidden)')"),"menu dismissed");
  console.log("PASS adjustable file rows, saved appearance, two archives from the selection menu");
  await capture("#fileRows","folder.png");
  async function space() {
    const key={key:" ",code:"Space",windowsVirtualKeyCode:32,nativeVirtualKeyCode:32};
    await call("Input.dispatchKeyEvent",{type:"rawKeyDown",...key});
    await call("Input.dispatchKeyEvent",{type:"keyUp",...key});
  }
  await evaluate(entry+".focus();"+entry+".click()");
  await space();
  await wait(()=>evaluate("document.querySelector('#viewerBody').textContent.includes('Morning light')"),"text preview");
  await capture("#viewer","preview.png");
  await space();
  assert(await evaluate("document.querySelector('#viewer').classList.contains('hidden')"));
  const docRow="document.querySelector('#fileRows [title=\"Z1.docx\"]')";
  await evaluate(docRow+".focus();"+docRow+".click()");
  await space();
  const body="document.querySelector('#viewerBody').textContent";
  await wait(()=>evaluate(body+".includes('Editorial review')"),"shared DOCX text preview");
  await capture("#viewer","quick-office.png");
  await key("ArrowRight","ArrowRight");
  await wait(()=>evaluate(body+".includes('00 FF 12 AB')"),"unknown format binary content");
  await evaluate("document.querySelector('#quickNext').click()");
  await wait(()=>evaluate(body+".includes('空のファイル')"),"zero-byte fallback");
  await key("ArrowRight","ArrowRight");
  await wait(()=>evaluate(body+".includes('テキスト形式を判定')"),"text sniff");
  await key("Escape","Escape");
  assert.equal(await evaluate("document.activeElement.title"),"Z4.notes");
  await evaluate(archiveA+".focus();"+archiveA+".click()");
  await space();
  await wait(()=>evaluate(body+".includes('Storyboard.txt')"),"archive member listing");
  await space();
  for (const [name,expected] of [["Z5.xlsx","Budget\t2026"],["Z6.pptx","Opening scene"],["Z7.odt","OpenDocument preview"],["Footage","Storyboard.txt"]]) {
    const selector="#fileRows [title="+JSON.stringify(name)+"]";
    await evaluate("document.querySelector("+JSON.stringify(selector)+").click();document.querySelector("+JSON.stringify(selector)+").focus()");
    await space();
    await wait(()=>evaluate(body+".includes("+JSON.stringify(expected)+")"),"preview "+name);
    await space();
  }
  await evaluate("document.documentElement.dataset.theme='light'");
  await capture("body","files-light.png");
  try {
    await call("Emulation.setDeviceMetricsOverride",{width:880,height:660,deviceScaleFactor:1,mobile:false});
    await wait(()=>evaluate("innerWidth===880 && Math.abs(document.querySelector('#workspace').clientWidth-document.querySelector('#browser').offsetWidth)<4"),"compact list fills the inspector space");
    if (await evaluate("document.querySelector('#app').dataset.sidebar === 'open'")) {
      await evaluate("document.querySelector('#sidebarCloseBtn').click()");
      await wait(()=>evaluate("document.querySelector('#sidebar').inert && getComputedStyle(document.querySelector('#sidebar')).visibility==='hidden'"),"dismiss compact navigation");
    }
    assert(await evaluate("document.querySelector('#searchInput').offsetWidth>0"));
    await evaluate("document.documentElement.dataset.theme='dark'");
    await capture("body","compact-dark.png");
  } finally {
    await call("Emulation.clearDeviceMetricsOverride");
    await evaluate("document.documentElement.dataset.theme='light'");
  }
  await evaluate("delete document.documentElement.dataset.theme");
  console.log("PASS common Quick Look Office, archive, binary, empty, extension-unknown text, arrow navigation, focus restore");
  if (process.env.FILNIO_QA_VIDEO) {
    const videoRow = "document.querySelector('#fileRows [title=\"Color bars.mkv\"]')";
    await evaluate(videoRow+".focus();"+videoRow+".click()");
    await space();
    await wait(()=>evaluate("document.querySelector('#viewer video')?.readyState >= 2"),"MKV decoded frame");
    await evaluate("document.querySelector('#viewer video').play()");
    await wait(()=>evaluate("document.querySelector('#viewer video')?.currentTime > 0.15"),"MKV playback clock");
    await capture("#viewer","video.png");
    // On macOS fullscreenchange can precede multiple native window resizes.
    await evaluate(`(() => {
      const changed = () => { window.qaLayoutChange = performance.now(); };
      window.addEventListener("resize",changed);
      document.addEventListener("fullscreenchange",changed);
      changed();
    })()`);
    async function clickAt(selector, count = 1) {
      // The sidebar toggle moves with the grid while its columns animate.
      await evaluate("Promise.allSettled(document.querySelector('#app').getAnimations().map(a=>a.finished)).then(()=>true)");
      let last, matches=0;
      const {x,y} = await wait(async () => {
        const target = await evaluate(`(() => {
          const el = document.querySelector(${JSON.stringify(selector)});
          if (!el || performance.now()-window.qaLayoutChange < 400) return null;
          const rect = el.getBoundingClientRect();
          const x=rect.x+rect.width/2, y=rect.y+rect.height/2;
          if (!el.contains(document.elementFromPoint(x,y))) return null;
          return {x,y,innerWidth,innerHeight};
        })()`);
        const current=JSON.stringify(target);
        matches = current===last ? matches+1 : 1;
        last=current;
        return target && matches >= 3 ? target : null;
      }, "stable pointer target "+selector);
      for (let clickCount=1; clickCount<=count; clickCount++) {
        for (const type of ["mousePressed","mouseReleased"]) {
          await call("Input.dispatchMouseEvent",{type,x,y,button:"left",clickCount});
        }
      }
    }
    for (const action of ["Space", "viewerCloseBtn", "viewerBackBtn"]) {
      if (action !== "Space") {
        await evaluate(videoRow+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
        await wait(()=>evaluate("document.querySelector('#viewer video')?.readyState >= 2"),"reopen video");
      }
      await clickAt("#viewer video",2);
      await wait(()=>evaluate("document.fullscreenElement?.id==='viewer'"),"video fullscreen");
      if (action === "Space") await space();
      else await clickAt("#"+action);
      await wait(()=>evaluate("document.querySelector('#viewer').classList.contains('hidden')"),"hide viewer via "+action);
      await wait(()=>evaluate("!document.fullscreenElement && !document.querySelector('#app').inert"),"release fullscreen via "+action);
      assert.equal(await evaluate("!!document.querySelector('#miniPlayer:not(.hidden)')"),action==="viewerBackBtn");
      const sidebar = "document.querySelector('#sidebarToggle').getAttribute('aria-expanded')";
      const initial = await evaluate(sidebar);
      await clickAt("#sidebarToggle");
      assert.notEqual(await evaluate(sidebar),initial,"sidebar blocked after "+action);
      await clickAt("#sidebarToggle");
      assert.equal(await evaluate(sidebar),initial);
      if (action === "viewerBackBtn") await clickAt("#miniCloseBtn");
      console.log("PASS fullscreen exit and pointer input via "+action);
    }
  }
  // Keep this large fixture out of all the earlier preview and drag tests.
  for (let i=1; i<=96; i++) await fs.mkdir(path.join(downloads,"Footage","Scene"+i));
  await evaluate(testFolder+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  const scene="document.querySelector('#fileRows [title=Scene84]')";
  await wait(()=>evaluate("!!"+scene),"96 folders");
  await evaluate(`(() => {
    for (const [id,value] of [["searchInput","Scene"],["typeFilter","folders"],["folderSort","name-desc"]]) {
      const control=document.getElementById(id);
      control.value=value; control.dispatchEvent(new Event(id==="searchInput"?"input":"change"));
    }
    const item=${scene};
    item.click(); item.focus(); item.scrollIntoView({block:"start"});
  })()`);
  const workspaceState=`(() => [
    document.querySelector("#searchInput").value, document.querySelector("#typeFilter").value,
    document.querySelector("#folderSort").value, document.querySelector("#fileRows .file-entry").title,
    document.querySelector("#fileRows .selected")?.title, document.querySelector("#fileRows").scrollTop
  ])()`;
  const original=await evaluate(workspaceState);
  assert.deepEqual(original.slice(0,5), ["Scene","folders","name-desc","Scene96","Scene84"]);
  assert(original[5]>0);
  await evaluate(scene+".dispatchEvent(new MouseEvent('auxclick',{bubbles:true,button:1}))");
  await wait(()=>evaluate("document.querySelector('#viewTitle').textContent==='Scene84' && !document.querySelector('#searchInput').value"),"clean tab");
  await evaluate("document.querySelector('#folderTabs [aria-label=現在のタブを閉じる]').click()");
  assert.deepEqual(await evaluate(workspaceState),original,"tab view restored");
  await evaluate(scene+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  await wait(()=>evaluate("document.querySelector('#viewTitle').textContent==='Scene84'"),"enter scene");
  await evaluate("document.querySelector('#backBtn').click()");
  await wait(()=>evaluate("!!"+scene),"back to filtered workspace");
  assert.deepEqual(await evaluate(workspaceState),original,"history view restored");
  console.log("PASS 96 folders, tab and history restore search, filter, sort, selection and scroll");
  await evaluate("document.querySelector('#homeBtn').click()");
  await wait(()=>evaluate("document.querySelector('#placesHeading').textContent==='最近開いたフォルダ'"),"recent folders on Home");
  assert(await evaluate("document.querySelector('.library-heading h2').textContent==='ホーム' && !document.querySelector('#sidebar').textContent.includes('ホームフォルダ')"));
  await evaluate("document.querySelector('#categoryGrid button').click()");
  await wait(()=>evaluate("!document.querySelector('#workspace').classList.contains('hidden')"),"resume from Home");
  console.log("PASS packaged launch, Downloads, file list, text preview, return to folder");
  await acceptOrganize({evaluate,call,wait,capture,downloads,button,home});
  await acceptLibrary({evaluate,call,wait,capture,downloads,button,home});
  await acceptViews({evaluate,wait,capture,downloads,button,home});
  await acceptPanes({evaluate,call,wait,capture,downloads,button});
  await evaluate("document.querySelector('#appearanceReset').click();document.querySelector('#searchInput').value=''");
  // Reload with a private listing. The simulated providers never connect to any real host.
  await evaluate("document.querySelector('#homeBtn').click()");
  await evaluate(`(()=>{
    const original = window.fetch;
    window.fetch = async (url,options) => {
      const endpoint = String(url).split("?")[0];
      if (endpoint === "/api/ssh-config") return Response.json({hosts:[{alias:"Studio",host:"studio.invalid"},{alias:"Archive",host:"archive.invalid"}]});
      if (endpoint === "/api/connect") return Response.json({sessionId:"fixture",cwd:"/"});
      if (endpoint === "/api/session/status") return Response.json({connected:true});
      if (endpoint === "/api/remote/list") return Response.json({path:"/",entries:[]});
      if (endpoint === "/api/disconnect") return Response.json({ok:true});
      if (endpoint === "/api/local/list") {
        const base = ${JSON.stringify(downloads)};
        const entries = [
          ["海辺の記録.mp4",5,1,"online"],["素材",4,2],["海辺の記録_編集版.mov",3,3,"resident"],
          ["夕暮れ.mp4",2,4,"unknown"],["波音.wav",1,5,"pinned"],["テロップ.txt",0,0]
        ].map(([name,m,a,status],i)=>({name,path:base+${JSON.stringify(path.sep)}+name,type:i===1?"directory":"file",size:1024*(i+1),
          modifiedAt:m ? new Date(2026,11,m,10,20).toISOString() : null,addedAt:a ? new Date(2026,11,a,12,30).toISOString() : null,
          ...(status==="pinned" ? {cloud:{state:status,complete:true}} : status ? {providerManaged:true,providerState:status} : {})}));
        return Response.json({entries,path:base});
      }
      return original(url,options);
    };
    document.querySelector("#recentRefreshBtn").click();
  })()`);
  await wait(()=>evaluate("document.querySelectorAll('#sshList [data-status=未接続]').length===2"),"saved hosts are not live sessions");
  await evaluate("document.querySelector('#sshList button').click()");
  await wait(()=>evaluate("document.querySelectorAll('#sshList [data-status=接続済み]').length===1"),"connected host");
  await evaluate(button+".click()");
  await wait(()=>evaluate("document.querySelectorAll('#fileRows .cloud-state').length===4"),"cloud statuses");
  await evaluate("document.querySelector('[data-date-column]').click()");
  const order = () => evaluate("[...document.querySelectorAll('#fileRows .file-entry')].map(item=>item.title)");
  const names = ["海辺の記録.mp4","素材","海辺の記録_編集版.mov","夕暮れ.mp4","波音.wav"];
  assert.deepEqual(await order(),[...names,"テロップ.txt"]);
  assert.equal(await evaluate("document.querySelector('#folderSort').value"),"modified-desc");
  await evaluate("document.querySelector('[data-date-column]').click()");
  assert.deepEqual(await order(),[...names].reverse().concat("テロップ.txt"));
  await evaluate("const sortControl=document.querySelector('#folderSort');sortControl.value='added-desc';sortControl.dispatchEvent(new Event('change'))");
  assert.deepEqual(await order(),[...names].reverse().concat("テロップ.txt"));
  assert.equal(await evaluate("document.querySelector('[data-date-column]').firstChild.nodeValue"),"追加日");
  assert(await evaluate("[...document.querySelectorAll('#fileRows .cloud-state')].every(e=>e.title && e.getAttribute('aria-label') && e.getBoundingClientRect().right < e.parentElement.querySelector('.modified').getBoundingClientRect().left)"));
  assert.equal(await evaluate("document.querySelectorAll('#fileRows .format-glyph[data-kind=video]').length"),3);
  await call("Input.dispatchMouseEvent",{type:"mouseMoved",x:1,y:1});
  assert(await evaluate("[...document.querySelectorAll('#fileRows .hover-play')].every(e=>!e.getClientRects().length)"));
  const point = await evaluate("(()=>{const r=document.querySelector('#fileRows [data-kind=video]').getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()");
  await call("Input.dispatchMouseEvent",{type:"mouseMoved",...point});
  await wait(()=>evaluate("[...document.querySelectorAll('#fileRows .hover-play')].filter(e=>e.getClientRects().length).length===1"),"one play control");
  assert(await evaluate("[...document.querySelectorAll('#fileRows .hover-play')].every(e=>e.offsetWidth<=24 && e.offsetHeight<=24)"));
  await call("Input.dispatchMouseEvent",{type:"mouseMoved",x:1,y:1});
  await evaluate("document.querySelector('[data-date-column]').click()");
  assert.deepEqual(await order(),[...names,"テロップ.txt"]);
  assert.equal(await evaluate("document.querySelectorAll('#sshList [data-status=接続済み]').length"),1);
  await wait(()=>evaluate("fetch('/api/appearance').then(r=>r.json()).then(p=>p.folderSorts?.[0]?.key==='added' && p.folderSorts[0].dir==='asc')"),"remember folder-specific date sort");
  await evaluate("document.querySelector('#favoriteToggle').click()");
  await wait(()=>evaluate("!!document.querySelector('.favorite-open')"),"pinned folder in sidebar");
  await capture("#browser","list-cloud.png");
  await evaluate("if(document.querySelector('#app').dataset.sidebar!=='open')document.querySelector('#sidebarToggle').click();document.querySelector('#sidebar').scrollTop=0");
  await delay(400);
  assert(await evaluate("document.querySelector('#sidebar').getBoundingClientRect().width>=200"));
  await capture("#browser","cloud-list.png");
  await capture("#sidebar","sidebar-state.png");
  await evaluate("document.querySelector('#sshList').scrollIntoView({block:'center'})");
  await delay(250);
  await capture("#sidebar","sidebar-ssh.png");
  await evaluate("document.querySelector('#disconnectBtn').click()");
  await wait(()=>evaluate("document.querySelectorAll('#sshList [data-status=未接続]').length===2"),"disconnect while browsing local files");
  assert.deepEqual(await order(),[...names,"テロップ.txt"]);
  console.log("PASS mixed date order, missing dates last, added date, provider states, video glyphs and connection labels");
} finally {
  if(socket?.readyState===1){socket.send(JSON.stringify({id:++seq,method:"Browser.close"}));await delay(500);socket.close();}
  if(child.exitCode===null) child.kill();
}
