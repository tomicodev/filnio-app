import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import {extractArchive} from "../archives.js";

const root = await fs.mkdtemp(path.join(os.tmpdir(),"filnio-archives-"));
try {
  const fixture=path.join(root,"source");
  await fs.mkdir(fixture);
  await fs.writeFile(path.join(fixture,"notes.txt"),"FILNIO archive acceptance");
  for (const [name,options] of [["Project.zip",["--format","zip"]],["Footage.7z",["--format","7zip"]],["Notes.tar.gz",["-z"]]]) {
    const source=path.join(root,name);
    execFileSync("tar",["-cf",source,...options,"-C",fixture,"notes.txt"]);
    const {destination,files}=await extractArchive(source);
    assert.equal(files,1);
    assert.equal(await fs.readFile(path.join(destination,"notes.txt"),"utf8"),"FILNIO archive acceptance");
    await assert.rejects(extractArchive(source),/同名/);
  }
  const invalid=path.join(root,"broken.zip");
  await fs.writeFile(invalid,"Not an archive");
  await assert.rejects(extractArchive(invalid));
  assert(!(await fs.readdir(root)).some(n => n==="broken" || n.startsWith(".filnio-unpack-")));
  console.log("ZIP, 7z, tar.gz, collision and damaged-archive isolation passed");
} finally { await fs.rm(root,{recursive:true,force:true}); }
