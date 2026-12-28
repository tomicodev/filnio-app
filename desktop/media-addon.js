import fs from "node:fs";
import path from "node:path";
import {execFile} from "node:child_process";
import {promisify} from "node:util";

function executable(file) {
  try {
    if (!file || !path.isAbsolute(file) || !fs.statSync(file).isFile()) return false;
    fs.accessSync(file, fs.constants.X_OK);
    return true;
  } catch { return false; }
}

export function findFfmpeg(custom, defaults = []) {
  const windows = process.platform === "win32";
  const name = windows ? "ffmpeg.exe" : "ffmpeg";
  const candidates = [custom, ...defaults];
  if (windows && process.env.LOCALAPPDATA) candidates.push(path.join(process.env.LOCALAPPDATA,"Microsoft","WinGet","Links",name));
  if (process.platform === "darwin") candidates.push("/opt/homebrew/bin/ffmpeg","/usr/local/bin/ffmpeg");
  for (const dir of (process.env.PATH || "").split(path.delimiter)) {
    if (path.isAbsolute(dir)) candidates.push(path.join(dir,name));
  }
  return candidates.find(executable) || "";
}

export function packageManager() {
  if (process.platform === "darwin") {
    const command = ["/opt/homebrew/bin/brew","/usr/local/bin/brew"].find(executable);
    if (command) return {name:"Homebrew",command,args:["install","ffmpeg"]};
  }
  if (process.platform === "win32" && process.env.LOCALAPPDATA) {
    const command = path.join(process.env.LOCALAPPDATA,"Microsoft","WindowsApps","winget.exe");
    if (fs.existsSync(command)) return {name:"WinGet",command,args:["install","--id","Gyan.FFmpeg","--exact","--source","winget","--scope","user","--disable-interactivity","--accept-package-agreements","--accept-source-agreements"]};
  }
  return null;
}

export async function installFfmpeg(manager) {
  await promisify(execFile)(manager.command, manager.args, {
    windowsHide:true, timeout:900000, maxBuffer:8*1024*1024,
    env:{...process.env, HOMEBREW_NO_AUTO_UPDATE:"1", HOMEBREW_NO_INSTALL_CLEANUP:"1"}
  }).catch(() => { throw new Error(manager.name + "でFFmpegを追加できませんでした。設定で既存のFFmpegを指定できます。"); });
}
