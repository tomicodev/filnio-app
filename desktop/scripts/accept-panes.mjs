import fs from "node:fs/promises";
import path from "node:path";
import assert from "node:assert/strict";

export async function acceptPanes({evaluate,call,wait,capture,downloads,button}) {
  const left = path.join(downloads,"Media");
  const right = path.join(downloads,"Delivery");
  await fs.mkdir(left);
  await fs.mkdir(right);
  await fs.mkdir(path.join(right,"Exports"));
  await fs.mkdir(path.join(left,"Footage"));
  await fs.mkdir(path.join(left,"Graphics"));
  await fs.mkdir(path.join(right,"Audio"));
  await fs.mkdir(path.join(left,"Originals"));
  await fs.writeFile(path.join(left,"Notes.txt"),"new version");
  await fs.writeFile(path.join(left,"Script.txt"),"revised");
  await fs.writeFile(path.join(left,"Rough cut.mp4"),"fixture");
  await fs.writeFile(path.join(right,"Notes.txt"),"existing");
  await fs.writeFile(path.join(right,"Credits.txt"),"credit");
  const one = "document";
  const two = "document.querySelector('#secondPane').contentDocument";
  const el = (doc,selector)=>doc+".querySelector("+JSON.stringify(selector)+")";
  const row = (doc,title)=>el(doc,'#fileRows [title="'+title+'"]');
  const until = (code,label)=>wait(()=>evaluate("Boolean("+code+")"),label);
  const click = (doc,id)=>evaluate(el(doc,id)+".click()");
  const enter = (doc,title)=>evaluate(row(doc,title)+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  const selected = (doc,title)=>row(doc,title)+"?.classList.contains('selected')";
  const key = (doc,key)=>evaluate(doc+".dispatchEvent(new KeyboardEvent('keydown',{bubbles:true,key:'"+key+"',"+(process.platform==="darwin"?"metaKey":"ctrlKey")+":true}))");
  const confirm = async doc=>{
    await until(el(doc,"#confirmDialog")+".open","transfer confirmation");
    await click(doc,"#confirmOkBtn");
  };
  await click(one,"#refreshBtn");
  await until(row(one,"Delivery"),"create second pane fixtures");
  await evaluate(row(one,"Delivery")+".click()");
  await click(one,"#splitToggle");
  await until(row(two,"Exports"),"right folder and independent bootstrap");
  await enter(one,"Media");
  await until(row(one,"Script.txt"),"left pane");
  await enter(two,"Exports");
  await until(el(two,"#pathInput")+".value.endsWith('Exports')","right history");
  assert(await evaluate("Boolean("+row(one,"Script.txt")+")"));
  await click(two,"#backBtn");
  await until(row(two,"Credits.txt"),"back only in right pane");
  await evaluate(row(one,"Script.txt")+".click()");
  await evaluate(row(two,"Credits.txt")+".click()");
  assert(await evaluate(selected(one,"Script.txt")+" && "+selected(two,"Credits.txt")));
  await click(two,"[data-date-column]");
  assert.equal(await evaluate(el(one,"#folderSort")+".value"),"name-asc");
  await call("Emulation.setDeviceMetricsOverride",{width:1100,height:610,deviceScaleFactor:1,mobile:false});
  await wait(()=>evaluate("innerWidth===1100 && "+two+".body.clientWidth>=500"),"balanced panes");
  await evaluate("document.documentElement.dataset.theme='light';"+two+".documentElement.dataset.theme='light'");
  await until("!document.querySelector('#toast.visible') && !"+two+".querySelector('#toast.visible')","dismiss prior toasts");
  await capture("body","panes.png");
  await call("Emulation.setDeviceMetricsOverride",{width:940,height:620,deviceScaleFactor:1,mobile:false});
  await until("innerWidth===940 && "+two+".body.clientWidth<480","compact panes");
  for (const doc of [one,two]) {
    assert(await evaluate("['.toolbar','#browser','#paneActions'].every(s=>{const b="+doc+".querySelector(s);return b.scrollWidth<=b.clientWidth+1})"),"no horizontal overflow");
  }
  await call("Emulation.clearDeviceMetricsOverride");
  await click(one,"#paneCopy");
  await until(el(two,"#confirmDialog")+".open","copy dialog");
  assert((await evaluate(el(two,"#confirmMessage")+".textContent")).includes(right));
  await confirm(two);
  await until(row(two,"Script.txt"),"copy to right");
  assert.equal(await fs.readFile(path.join(right,"Script.txt"),"utf8"),"revised");
  assert.equal(await fs.readFile(path.join(left,"Script.txt"),"utf8"),"revised");
  await evaluate(row(one,"Notes.txt")+".click()");
  await click(one,"#paneMove");
  await until(el(two,"#toast")+".textContent.includes('同名')","refuse colliding move");
  assert.equal(await fs.readFile(path.join(left,"Notes.txt"),"utf8"),"new version");
  assert.equal(await fs.readFile(path.join(right,"Notes.txt"),"utf8"),"existing");
  await evaluate(row(one,"Notes.txt")+".focus()");
  await key(el(one,"#fileRows"),"c");
  await key(el(two,"#fileRows"),"v");
  await confirm(two);
  await until(row(two,"Notes copy.txt"),"clipboard copy without overwrite");
  assert.equal(await fs.readFile(path.join(right,"Notes copy.txt"),"utf8"),"new version");
  await evaluate(row(two,"Credits.txt")+".click()");
  await click(two,"#paneMove");
  await confirm(one);
  await until(row(one,"Credits.txt")+" && !"+row(two,"Credits.txt"),"reverse move");
  await assert.rejects(fs.stat(path.join(right,"Credits.txt")),{code:"ENOENT"});
  assert.equal(await fs.readFile(path.join(left,"Credits.txt"),"utf8"),"credit");
  // A drag is scoped to the other pane. A cancel cannot start a copy or a move.
  const drag = async () => {
    await evaluate('(()=>{const dt=new DataTransfer(); const from='+row(one,"Script.txt")+', to='+row(two,"Exports")+';'+
      'from.dispatchEvent(new DragEvent("dragstart",{dataTransfer:dt,bubbles:true}));'+
      'to.dispatchEvent(new DragEvent("dragover",{dataTransfer:dt,bubbles:true,cancelable:true}));'+
      'to.dispatchEvent(new DragEvent("drop",{dataTransfer:dt,bubbles:true,cancelable:true}));'+
      'from.dispatchEvent(new DragEvent("dragend",{dataTransfer:dt,bubbles:true}));})()');
    await until(el(two,"#confirmDialog")+".open","cross-pane drag");
    assert((await evaluate(el(two,"#confirmMessage")+".textContent")).includes(path.join(right,"Exports")));
  };
  await drag();
  await click(two,"#confirmCancelBtn");
  await assert.rejects(fs.stat(path.join(right,"Exports","Script.txt")),{code:"ENOENT"});
  await drag();
  await confirm(two);
  await until("!"+el(two,"#paneActions span")+".textContent.includes('処理中')","finish cross-pane drop");
  assert.equal(await fs.readFile(path.join(right,"Exports","Script.txt"),"utf8"),"revised");
  await click(one,"#paneSwap");
  assert(await evaluate(el(one,"#app")+".getBoundingClientRect().left > "+el(one,"#secondPane")+".getBoundingClientRect().left"));
  assert.equal(await evaluate(el(one,"#paneCopy")+".textContent"),"左へコピー");
  await click(two,"#splitToggle");
  await until("!document.querySelector('#secondPane')","close split");
  assert(await evaluate("!!"+row(one,"Credits.txt")));
  await click(one,"#homeBtn");
  await evaluate(button+".click()");
  await until(row(one,"Delivery"),"return to Downloads after split");
  console.log("PASS independent navigation, sort, selection, resize, copy, duplicate handling, reverse move and swap");
}
