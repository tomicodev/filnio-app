import fs from "node:fs/promises";
import path from "node:path";

// The worker has no server, credentials or renderer access. It reads one request
// and only emits batches of names and attributes. No file payloads are opened.
export async function searchDirectory({base,query,recursive,extended},res) {
    const fold = name => name.normalize("NFC").toLowerCase();
    const needle = fold(query.trim());
    const start = Date.now();
    // Bound the live frontier rather than permanently excluding children after a
    // fixed number of *visited* directories. Release processed path references.
    // Visit nearby folders first so a deep, slow cloud branch cannot hide its siblings.
    const pending = [base];
    let head = 0;
    const budget = extended ? {ms:180000,items:1000000,hits:2000,folders:100000}
                            : {ms:60000,items:200000,hits:500,folders:50000};
    let busyTree = false;
    let batch = [], scanned = 0, matched = 0, skipped = 0, lastUpdate = 0;
    let limit = "";
    res.set({"Content-Type":"application/x-ndjson; charset=utf-8","Cache-Control":"no-store"});
    // A provider can block inside opendir/read for longer than the budget.
    // End the HTTP stream independently. A late OS result must not reopen it.
    const stopped = () => res.destroyed || res.writableEnded;
    const deadline = setTimeout(() => {
      if (stopped()) return;
      const partial = "制限時間に達しました。ここまでの結果を表示しています。";
      res.end(JSON.stringify({entries:batch,scanned,matched,skipped,done:true,limit:partial,error:""}) + "\n");
    },budget.ms);
    const clearDeadline = () => clearTimeout(deadline);
    res.once("close",clearDeadline);
    const send = async (done = false, error = "") => {
      if (stopped()) return;
      if (done) clearDeadline();
      const line = JSON.stringify({entries:batch,scanned,matched,skipped,done,limit,error});
      batch = [];
      lastUpdate = Date.now();
      if (!res.write(line + "\n") && !res.destroyed) {
        await new Promise(resolve => {
          const resume = () => {
            res.off("drain",resume);
            res.off("close",resume);
            resolve();
          };
          res.once("drain",resume);
          res.once("close",resume);
        });
      }
    };
    await send();
    while (head < pending.length && !stopped() && !limit) {
      if (Date.now()-start >= budget.ms) {
        limit = "検索範囲の上限に達しました。フォルダを絞ってください。";
        break;
      }
      const parent = pending[head];
      pending[head++] = null;
      if (head >= 4096 && head * 2 >= pending.length) {
        pending.splice(0,head);
        head = 0;
      }
      try {
        // Do not follow links discovered inside the tree, including junctions.
        if (parent !== base && (await fs.lstat(parent)).isSymbolicLink()) continue;
        if (stopped()) return;
        const dir = await fs.opendir(parent);
        if (stopped()) { await dir.close(); return; }
        for await (const item of dir) {
          if (stopped()) return;
          if (scanned >= budget.items || Date.now() - start >= budget.ms) {
            limit = "検索範囲の上限に達しました。フォルダを絞ってください。";
            break;
          }
          scanned++;
          const directory = item.isDirectory();
          if (item.isSymbolicLink() || (!directory && !item.isFile())) continue;
          const fullPath = path.join(parent,item.name);
          if (directory && recursive) {
            if (pending.length - head < budget.folders) pending.push(fullPath);
            else { skipped++; busyTree = true; }
          }
          if (fold(item.name).includes(needle)) {
            const meta = await fs.lstat(fullPath).catch(()=>null);
            if (stopped()) return;
            if (meta?.isSymbolicLink()) continue;
            batch.push({name:item.name,path:fullPath,parent,relativeParent:path.relative(base,parent),
              modifiedAt:meta?.mtime || null,type:directory ? "directory" : "file"});
            if (++matched === budget.hits) {
              limit = "先頭" + budget.hits + "件を表示しています。名前を絞ってください。";
              break;
            }
          }
          if (batch.length >= 32 || Date.now() - lastUpdate >= 150) await send();
        }
      } catch {
        if (stopped()) return;
        if (parent === base) {
          await send(true,"フォルダを開けません。場所とアクセス権を確認してください。");
          res.end();
          return;
        }
        skipped++;
      }
    }
    if (!stopped()) {
      if (busyTree && !limit) limit = "未検索のフォルダがあります。";
      await send(true);
      res.end();
    }
}

if (process.argv[2] === "--filnio-search" && process.send) {
  process.once("disconnect",()=>process.exit(0));
  process.once("message", args=>{
    const sink = {
      set(){},
      once:(...a)=>process.stdout.once(...a),
      off:(...a)=>process.stdout.off(...a),
      write(line){return process.stdout.write(line);},
      end(line){
        this.writableEnded=true;
        process.stdout.end(line,()=>process.exit(0));
      }
    };
    searchDirectory(args,sink).catch(()=>process.exit(1));
  });
}
