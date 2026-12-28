import assert from "node:assert/strict";
import fs from "node:fs/promises";
import path from "node:path";

// Runs inside the disposable profile from accept-packaged, before its provider mocks.
export async function acceptLibrary({evaluate,wait,capture,downloads,button,home}) {
  assert.equal(path.resolve(downloads),path.resolve(home,"Downloads"));
  const root = path.join(downloads,"Library tests");
  const to = path.join(root,"Delivery");
  await fs.mkdir(root);
  await fs.mkdir(to);
  await fs.writeFile(path.join(root,"Interview.txt"),"Story 1");
  await fs.writeFile(path.join(root,"Credits.md"),"Names");
  const el = selector => "document.querySelector("+JSON.stringify(selector)+")";
  const row = name => el('#fileRows .file-entry[title="'+name+'"]');
  const click = selector => evaluate(el(selector)+".click()");
  const until = (condition,label)=>wait(()=>evaluate("Boolean("+condition+")"),label);
  const read = async()=>JSON.parse(await fs.readFile(path.join(home,".filnio","organizer.json"),"utf8"));
  const go = async()=>{
    await click("#homeBtn");
    await evaluate(button+".click()");
    await until(el("#pathInput")+".value.endsWith('Downloads') && "+row("Library tests"),"Downloads");
  };
  await go();
  await evaluate(row("Library tests")+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  await until(row("Interview.txt"),"test folder");
  const drop = (source,destination)=>evaluate("(()=>{const row="+row(source)+",dataTransfer=new DataTransfer();row.dispatchEvent(new DragEvent('dragstart',{bubbles:true,dataTransfer}));"+el(destination)+".dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer}));row.dispatchEvent(new DragEvent('dragend',{bubbles:true,dataTransfer}))})()");
  await drop("Delivery","#favoriteList .side-title");
  await until(el(".favorite-open[data-favorite]")+"?.dataset.favorite.endsWith('Delivery')","pin destination");
  await drop("Interview.txt",".favorite-open[data-favorite]");
  await wait(async()=>await fs.readFile(path.join(to,"Interview.txt"),"utf8")==="Story 1","copy into favorite");
  assert.equal(await fs.readFile(path.join(root,"Interview.txt"),"utf8"),"Story 1");
  await click("#favoriteList .favorite-remove");
  await until(el("#favoriteList .favorite-hint"),"unpin copied folder");
  await evaluate(row("Interview.txt")+".click()");
  await evaluate("(()=>{const input="+el("#searchInput")+";input.value='>タグ';input.dispatchEvent(new Event('input',{bubbles:true}));})()");
  await until(el("#commandPalette")+"?.open && "+el("#commandPalette button.current")+"?.textContent==='タグを編集'","search commands");
  await click("#commandPalette button.current");
  await until(el("#tagEditor")+"?.open","edit tags");
  for (const [name,color] of [["素材",3],["確認中",1]]) {
    await evaluate(el("#tagName")+".value="+JSON.stringify(name)+";"+el("#tagColor")+".value="+color);
    await click("#tagAdd");
  }
  await capture("#tagEditor","edit-tags.png");
  await click("#tagApply");
  await until("document.querySelectorAll('#fileRows .tag-dot').length===2","tag colors");
  assert.deepEqual((await read()).tags.map(tag=>tag.color),[3,1]);
  await click("#tagList .tag-filter");
  assert.equal(await evaluate("document.querySelectorAll('#fileRows .file-entry').length"),1);
  await click("#tagList .tag-filter");
  await click("#deepSearchBtn");
  await evaluate("(()=>{const input="+el("#deepSearchInput")+";input.value='Interview';input.dispatchEvent(new Event('input',{bubbles:true}));})()");
  await until("document.querySelectorAll('.deep-result').length===2","search original and copy");
  await click("#deepSearchSave");
  await until(el("#savedSearches .saved-search"),"save query");
  await click("#deepSearchClose");
  await fs.writeFile(path.join(to,"Interview-notes.md"),"new");
  await go();
  await click("#savedSearches .saved-search");
  await until("document.querySelectorAll('.deep-result').length===3","saved search reruns in original folder");
  await click("#deepSearchSave");
  await until("!"+el("#savedSearches .saved-search"),"unpin search");
  await click("#deepSearchClose");
  assert.equal((await read()).searches.length,0);
  await go();
  console.log("PASS copy via favorite, command search, multiple color tags and filter, persisted query and fresh results");
}
