import assert from "node:assert/strict";
import fs from "node:fs/promises";
import path from "node:path";
import {pathToFileURL} from "node:url";
import {groupEntries} from "../public/views.js";

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
  const set = [{name:"a",type:"file",size:18,modifiedAt:"2026-02-12T11:00:00"},
    {name:"b",type:"directory",size:0,modifiedAt:null},
    {name:"c",type:"file",size:44,modifiedAt:"2026-03-07T10:00:00"},
    {name:"d",type:"file",size:3e9,modifiedAt:"2026-02-12T13:00:00"}];
  const check = (groupBy,sortDir,foldersFirst = false) => groupEntries(set,{groupBy,sort:groupBy,sortDir,foldersFirst},
    entry=>entry.type==="directory" ? "フォルダ" : "MOV").map(e=>e.name).join("");
  assert.equal(check("none","asc"),"abcd");
  assert.equal(check("modified","asc"),"adcb");
  assert.equal(check("modified","desc"),"cadb");
  assert.equal(check("size","desc"),"dacb");
  assert.equal(check("kind","asc",true),"bacd");
  assert.equal(set.map(e=>e.name).join(""),"abcd");
  console.log("PASS grouping order, date boundaries, missing data and directory priority");
}

export async function acceptViews({evaluate,wait,capture,downloads,button,home}) {
  assert.equal(path.resolve(downloads),path.resolve(home,"Downloads"));
  const root = path.join(downloads,"Views");
  const sub = path.join(root,"Z-Exports");
  await fs.mkdir(root);
  await fs.mkdir(sub);
  await fs.mkdir(path.join(sub,"Deliverables"));
  await fs.writeFile(path.join(root,"C-Notes.txt"),"Views QA");
  for (const [name,color] of [["A-Sea.svg","#1c7899"],["B-Sky.svg","#9c4471"]]) {
    const svg = '<svg xmlns="http://www.w3.org/2000/svg" width="960" height="540">' +
      '<rect width="960" height="540" fill="'+color+'"/><circle cx="710" cy="150" r="76" fill="#ffe8aa"/>' +
      '<path d="M0 356L300 114 580 355 777 279 960 341V540H0Z" fill="#132d4d"/>' +
      '<path d="M0 401Q230 336 640 417T960 375V540H0Z" fill="#72bed2"/></svg>';
    await fs.writeFile(path.join(root,name),svg);
  }
  const el = selector=>"document.querySelector("+JSON.stringify(selector)+")";
  const row = title=>el('#fileRows .file-entry[title="'+title+'"]');
  const until = (expression,label)=>wait(()=>evaluate("Boolean("+expression+")"),label);
  const set = (id,value)=>evaluate("(()=>{const x="+el("#"+id)+";x.value="+JSON.stringify(value)+";x.dispatchEvent(new Event('change',{bubbles:true}));})()");
  const saved = await evaluate("['viewModeSelect','foldersFirst','folderGroup'].map(id=>document.getElementById(id).value)");
  const names = ()=>evaluate("[...document.querySelectorAll('#fileRows .file-entry')].map(el=>el.title)");
  const goDownloads = async ()=>{
    await evaluate(el("#homeBtn")+".click();"+button+".click()");
    await until(row("Views"),"open Downloads with views fixture");
  };
  await goDownloads();
  await evaluate(row("Views")+".dispatchEvent(new MouseEvent('dblclick',{bubbles:true}))");
  await until(row("A-Sea.svg"),"views fixture");
  await set("viewModeSelect","list");
  await set("foldersFirst","1");
  assert.equal((await names())[0],"Z-Exports");
  await set("foldersFirst","0");
  assert.equal((await names())[0],"A-Sea.svg");
  await set("folderGroup","kind");
  assert.equal(await evaluate("document.querySelectorAll('#fileRows .view-group').length"),3);
  await set("folderGroup","modified");
  assert(await evaluate("document.querySelectorAll('#fileRows .view-group').length > 0"));
  await capture("#browser","view-groups.png");
  await set("folderGroup","none");
  await set("viewModeSelect","columns");
  await evaluate(row("Z-Exports")+".click()");
  await until(el('.parent-column [aria-current="location"]')+" && "+el('.child-column .column-link'),"folder levels");
  assert.equal(await evaluate(el('.child-column .column-name')+".textContent"),"Deliverables");
  await capture("#browser","view-columns.png");
  await evaluate(el('.child-column .column-link')+".click()");
  await until(el('#pathInput')+".value.endsWith('Deliverables')","open child column");
  const ancestor = "[...document.querySelectorAll('.parent-column .column-title')].find(el=>el.title===" + JSON.stringify(root) +")";
  await until(ancestor,"grandparent navigation column");
  await evaluate(ancestor+".click()");
  await until(row("A-Sea.svg"),"grandparent listing");
  await set("viewModeSelect","gallery");
  await evaluate(row("A-Sea.svg")+".click()");
  await until(el(".gallery-open img")+"?.naturalWidth===960","gallery image");
  assert.equal(await evaluate("document.querySelectorAll('#fileRows.gallery .file-entry').length"),4);
  await evaluate(el(".gallery-next")+".click()");
  await until(row("B-Sky.svg")+"?.getAttribute('aria-pressed')==='true' && "+el(".gallery-open img")+"?.naturalWidth===960","gallery navigation");
  await capture("#browser","view-gallery.png");
  await set("folderGroup",saved[2]);
  await set("foldersFirst",saved[1]);
  await set("viewModeSelect",saved[0]);
  await goDownloads();
  console.log("PASS folders first, grouping, three-level column navigation, gallery images and filmstrip");
}
