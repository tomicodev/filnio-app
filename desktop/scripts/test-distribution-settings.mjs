// Run with node --test scripts/test-distribution-settings.mjs.
// All homes and credentials are synthetic. Never open a non-loopback connection.
import assert from "node:assert/strict";
import {test} from "node:test";
import http from "node:http";
import os from "node:os";
import fs from "node:fs/promises";
import path from "node:path";
import {randomUUID} from "node:crypto";

test("LifeOS distribution settings", async t => {
  const home = await fs.mkdtemp(path.join(os.tmpdir(),"filnio-settings-"));
  const savedEnv = {...process.env};
  Object.assign(process.env, {HOME:home, USERPROFILE:home});
  assert.equal(os.homedir(), home);
  for (const key of Object.keys(process.env)) if (/^(LIFEOS_|FILEHUB_|FILNIO_)/i.test(key)) delete process.env[key];
  const dir = path.join(home, ".filnio");
  const file = path.join(dir,"config.json");
  const old = randomUUID(), fresh = randomUUID();
  const sealed = new Map();
  const cipher = {
    encrypt(text) { const id=randomUUID(); sealed.set(id,text); return id; },
    decrypt(id) { if (!sealed.has(id)) throw Error("fixture unavailable"); return sealed.get(id); }
  };
  const clients=[];
  let app;
  t.after(async()=>{
    await app?.close();
    for (const server of clients) { server.closeAllConnections(); server.close(); }
    process.env = savedEnv;
    await fs.rm(home, {recursive:true,force:true});
  });
  const {startFILNIOServer} = await import("../app-server.js");
  const calls=[], sources=[];
  const receiver=async name=>{
    const server=http.createServer((req,res)=>{
      const a=req.headers.authorization;
      calls.push([name, !a ? "none" : a==="Bearer "+old ? "old" : a==="Bearer "+fresh ? "new" : "unknown"]);
      if(name==="redirect")return res.writeHead(302,{location:second}).end();
      res.writeHead(200,{"content-type":"application/json"});
      res.end(JSON.stringify({data:{contractVersion:1,policy:{secretsIncluded:false},sources}}));
    });
    clients.push(server);
    await new Promise(resolve=>server.listen(0,"127.0.0.1",resolve));
    return "http://127.0.0.1:"+server.address().port;
  };
  const first=await receiver("first"), second=await receiver("second"), redirect=await receiver("redirect");
  async function start(credentialCipher=cipher) {
    await app?.close();
    app=await startFILNIOServer({host:"127.0.0.1",port:0,credentialCipher});
  }
  async function request(route,body,status=200) {
    const res=await fetch(app.url+"/api/"+route,body?{method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(body)}:{});
    const data=await res.text();
    assert.ok(!data.includes(old)&&!data.includes(fresh),"response must not include credentials");
    assert.equal(res.status,status);
    return JSON.parse(data);
  }
  async function expectCall(name,kind) {
    calls.length=0;
    await request("servers");
    assert.deepEqual(calls,[[name,kind]]);
  }
  const read=()=>fs.readFile(file,"utf8");
  await fs.mkdir(dir);
  await fs.writeFile(file,JSON.stringify({lifeOsBaseUrl:first,lifeOsApiToken:old,untouched:73}));
  await t.test("seal a legacy value before the first request and keep unrelated settings",async()=>{
    await start();
    const body=await read();
    assert.ok(!body.includes(old));
    const settings=JSON.parse(body);
    assert.ok(settings.lifeOsCredential?.startsWith("enc:v1:") && !settings.lifeOsApiToken);
    assert.equal(settings.untouched,73);
    assert.equal((await request("config")).hasToken,true);
    await expectCall("first","old");
  });
  await t.test("same normalized URL retains access; changing ports clears it across restart",async()=>{
    await request("config",{lifeOsBaseUrl:first+"/"});
    await expectCall("first","old");
    await request("config",{lifeOsBaseUrl:second});
    assert.equal((await request("config")).hasSavedToken,false);
    await start();
    await expectCall("second","none");
    await request("config",{lifeOsApiToken:fresh});
    assert.ok(!(await read()).includes(fresh));
    await expectCall("second","new");
  });
  await t.test("URL override cannot reuse a saved token; a paired external token remains supported",async()=>{
    process.env.LIFEOS_BASE_URL=first;
    await start();
    await expectCall("first","none");
    process.env.LIFEOS_API_TOKEN=old;
    await expectCall("first","old");
    delete process.env.LIFEOS_BASE_URL;
    delete process.env.LIFEOS_API_TOKEN;
    await start();
    await expectCall("second","new");
  });
  await t.test("a changed on-disk URL cannot retarget a sealed credential",async()=>{
    const settings=JSON.parse(await read());
    settings.lifeOsBaseUrl=first;
    await fs.writeFile(file, JSON.stringify(settings));
    await start();
    await expectCall("first","none");
    await request("config",{lifeOsApiToken:""});
    assert.equal((await request("config")).hasSavedToken,false);
  });
  await t.test("do not follow a redirect; deletion remains in effect",async()=>{
    await request("config",{lifeOsBaseUrl:redirect,lifeOsApiToken:old});
    await expectCall("redirect","old");
    await request("config",{lifeOsApiToken:""});
    await expectCall("redirect","none");
  });
  await t.test("no external fallback after a settings change, even after restart",async()=>{
    await fs.writeFile(path.join(dir,"lifeos-api-token"),old);
    process.env.LIFEOS_API_TOKEN=old;
    await request("config",{lifeOsBaseUrl:first});
    await start();
    await expectCall("first","none");
    delete process.env.LIFEOS_API_TOKEN;
    await fs.unlink(path.join(dir,"lifeos-api-token"));
  });
  await t.test("refuse unsafe URLs; accept HTTPS, loopback, LAN and private overlay URLs",async()=>{
    for(const url of ["https://"+old+"@invalid.example","http://public.invalid","file:///invalid","https://invalid.example/?s="+fresh,"bad"])
      await request("config",{lifeOsBaseUrl:url},400);
    for(const url of ["https://example.invalid/path","http://localhost:8123","http://[::1]:8000","http://192.168.1.24","http://10.2.22.8","http://172.16.2.5","http://100.64.0.9"])
      await request("config",{lifeOsBaseUrl:url});
    await request("config",{lifeOsBaseUrl:first});
  });
  await t.test("without OS encryption, token saves and plaintext reuse stop safely",async()=>{
    await fs.writeFile(file,JSON.stringify({lifeOsBaseUrl:first,lifeOsApiToken:old}));
    await start(null);
    const before=await read();
    await expectCall("first","none");
    await request("config",{lifeOsApiToken:fresh},400);
    assert.ok(before===await read(),"failed save must preserve existing data");
    await request("config",{lifeOsApiToken:""});
  });
  await t.test("missing keychain leaves the legacy file intact and does not send its token",async()=>{
    const legacy=JSON.stringify({lifeOsBaseUrl:first,lifeOsApiToken:old,keep:"unchanged"});
    await fs.writeFile(file,legacy);
    await start({encrypt(){throw Error(old);},decrypt(){throw Error(old);}});
    assert.ok(await read()===legacy);
    await expectCall("first","none");
    await request("config",{lifeOsApiToken:fresh},400);
    assert.ok(await read()===legacy);
  });
  await t.test("concurrent writes preserve unrelated settings and the endpoint binding",async()=>{
    await start();
    await Promise.all([request("config",{lifeOsApiToken:fresh}),request("config",{redlinePath:"fixture"})]);
    const updated=JSON.parse(await read());
    assert.ok(updated.redlinePath==="fixture" && updated.keep==="unchanged");
    await expectCall("first","new");
  });
  await t.test("a failed SFTP connection never sends credentials to an alternate host or port",async sub=>{
    const {default:SftpClient}=await import("ssh2-sftp-client");
    const attempts=[];
    // Observe the selected endpoint at the transport boundary. No SSH traffic.
    sub.mock.method(SftpClient.prototype,"connect",async options=>{
      attempts.push({host:options.host,port:options.port,
        saved:[options.password===old,options.privateKey===fresh,options.passphrase===old]});
      throw Error("fixture offline");
    });
    sub.mock.method(SftpClient.prototype,"end",async()=>{});
    const primary={host:"127.0.0.1",port:8122};
    const otherHost={host:"127.0.0.2",port:8122};
    const otherPort={host:"127.0.0.1",port:8222};
    sources.push({id:"test",displayName:"test",loginUser:"user",protocol:"sftp",
      routes:[primary,otherHost,otherPort]});
    await request("servers",{...primary,name:"test",protocol:"sftp",username:"user",
      password:old,privateKey:fresh,passphrase:old});
    const body={serverId:"lifeos:test"};
    await request("connect",body,400);
    assert.deepEqual(attempts,[{...primary,saved:[true,true,true]}]);
    for (const override of [otherHost, otherPort, {username:"different"}]) {
      await request("connect",{...body,...override},400);
    }
    assert.equal(attempts.length,1);
    await request("connect",{...body,...otherHost,password:randomUUID()},400);
    assert.deepEqual(attempts[1],{...otherHost,saved:[false,false,false]});
    sources.length=0;
  });
  await t.test("corrupt configuration survives a failed save",async()=>{
    await fs.writeFile(file,"{");
    await start();
    await request("config",{lifeOsBaseUrl:first},400);
    assert.equal(await read(),"{");
  });
});
