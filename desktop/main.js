import crypto from "node:crypto";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { app, BrowserWindow, dialog, ipcMain, Menu, nativeImage, nativeTheme, safeStorage, screen, shell } from "electron";
import { installFfmpeg, packageManager } from "./media-addon.js";
import { setupMacStorage } from "./macos-storage.js";
import { startFILNIOServer } from "./app-server.js";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
let apiServer;
let mainWindow;
const accessToken = crypto.randomBytes(24).toString("hex");
let creatingWindow;

// Single-instance lock: a second launch focuses the existing window instead of
// starting another private API server.
const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
} else {
  app.on("second-instance", () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.focus();
    }
  });
  app.whenReady().then(openWindow);
}

// --- Window state persistence (size / position / maximized) -----------------

const windowStateFile = path.join(os.homedir(), ".filnio", "window.json");

function readWindowState() {
  try {
    return JSON.parse(fs.readFileSync(windowStateFile, "utf8"));
  } catch {
    return null;
  }
}

function saveWindowState(win) {
  try {
    const bounds = win.getNormalBounds();
    const state = { ...bounds, maximized: win.isMaximized() };
    fs.mkdirSync(path.dirname(windowStateFile), { recursive: true });
    fs.writeFileSync(windowStateFile, `${JSON.stringify(state, null, 2)}\n`, "utf8");
  } catch {
    // Persisting window state is best-effort.
  }
}

// Only restore bounds that still intersect a connected display, so the window
// never comes back off-screen after a monitor change.
function restorableBounds(state) {
  if (!state || ![state.x, state.y, state.width, state.height].every(Number.isFinite)) return null;
  const visible = screen.getAllDisplays().some((display) => {
    const area = display.workArea;
    return (
      state.x < area.x + area.width - 40 &&
      state.x + state.width > area.x + 40 &&
      state.y < area.y + area.height - 40 &&
      state.y + state.height > area.y
    );
  });
  return visible ? { x: state.x, y: state.y, width: state.width, height: state.height } : null;
}

// Only consult the login keychain when a saved credential is actually needed.
function buildCredentialCipher() {
  function requireKeychain() {
    if (!safeStorage.isEncryptionAvailable() ||
        (process.platform === "linux" && safeStorage.getSelectedStorageBackend() === "basic_text")) {
      throw new Error("OSの資格情報ストアを利用できません。");
    }
  }
  return {
    encrypt(value) {
      requireKeychain();
      return safeStorage.encryptString(value).toString("base64");
    },
    decrypt(base64) {
      requireKeychain();
      return safeStorage.decryptString(Buffer.from(base64, "base64"));
    }
  };
}

function openWindow() {
  if (!creatingWindow) creatingWindow = createWindow().finally(() => { creatingWindow = null; });
  return creatingWindow;
}

ipcMain.handle("filnio-pick-folders", async event => {
  if (!mainWindow || event.sender !== mainWindow.webContents || event.senderFrame !== event.sender.mainFrame ||
      !apiServer || new URL(event.senderFrame.url).origin !== apiServer.url) return [];
  const choice = await dialog.showOpenDialog(mainWindow,{title:"お気に入りに追加",properties:["openDirectory","multiSelections"]});
  return choice.canceled ? [] : choice.filePaths;
});

ipcMain.handle("filnio-file-thumbnail", async (event, file) => {
  if (!mainWindow || event.sender !== mainWindow.webContents || event.senderFrame !== event.sender.mainFrame ||
      !apiServer || new URL(event.senderFrame.url).origin !== apiServer.url ||
      typeof file !== "string" || !path.isAbsolute(file)) return null;
  try {
    if (!(await fs.promises.stat(file)).isFile()) return null;
    const image = await nativeImage.createThumbnailFromPath(file, {width:960, height:760});
    return image.isEmpty() ? null : image.toDataURL();
  } catch { return null; }
});

ipcMain.on("filnio-drag-out", (event, files) => {
  if (!mainWindow || event.sender !== mainWindow.webContents || event.senderFrame !== event.sender.mainFrame ||
      !apiServer || new URL(event.senderFrame.url).origin !== apiServer.url) return;
  if (!Array.isArray(files) || !files.length || !files.every(file => typeof file === "string" && path.isAbsolute(file))) return;
  event.sender.startDrag({file:files[0], files, icon:path.join(__dirname,"build","icon.png")});
});

async function createWindow() {
  // Fresh random token every launch; the built-in API only answers requests
  // carrying it, so no other local process (or DNS-rebinding page) can drive it.
  apiServer ??= await startFILNIOServer({
    host: "127.0.0.1",
    port: 0,
    staticDir: path.join(__dirname, "public"),
    accessToken,
    credentialCipher: buildCredentialCipher(),
    enforceLoopbackHost: true,
    setupManagedNAS: process.platform === "darwin" ? async input => {
      const answer = await dialog.showMessageBox(mainWindow, {type:"question", title:"NASに接続",
        message:"このMacにNASを追加しますか？", detail:String(input.alias) + "  " + String(input.root) +
          "\nログイン時に接続します。キャッシュ上限の目安は " + Number(input.cacheGiB) + " GiB です。",
        buttons:["キャンセル","接続"], defaultId:1, cancelId:0});
      if (answer.response !== 1) throw Error("接続を取り消しました。");
      return setupMacStorage(input, path.join(process.resourcesPath,"nas"));
    } : null,
    selectArchiveTool: async () => {
      const choice = await dialog.showOpenDialog(mainWindow,{title:"libarchiveのbsdtarを選択",properties:["openFile"]});
      return choice.canceled ? null : choice.filePaths[0];
    },
    installMediaAddon: async () => {
      const manager = packageManager();
      if (!manager) throw new Error("パッケージ管理ツールを検出できません。既存のFFmpegのパスを指定してください。");
      const answer = await dialog.showMessageBox(mainWindow, {
        type:"question", title:"拡張再生を追加", message:manager.name + "でFFmpegをインストールしますか？",
        detail:"配布元からFFmpegと必要なライブラリを取得し、この端末に追加します。完了後はFILNIO内で再生できます。",
        buttons:["キャンセル","インストール"], defaultId:0, cancelId:0
      });
      if (answer.response !== 1) throw new Error("インストールを取り消しました。");
      await installFfmpeg(manager);
    },
    trashLocal: (target) => shell.trashItem(target),
    openLocal: (target) => shell.openPath(target)
  });

  const savedState = readWindowState();
  const bounds = restorableBounds(savedState);

  mainWindow = new BrowserWindow({
    width: bounds?.width || 1280,
    height: bounds?.height || 820,
    ...(bounds ? { x: bounds.x, y: bounds.y } : {}),
    minWidth: 940,
    minHeight: 620,
    title: "FILNIO",
    icon: path.join(__dirname, "build", process.platform === "win32" ? "icon.ico" : "icon.png"),
    // Match the CSS --bg tokens so the pre-paint flash follows the OS theme.
    backgroundColor: nativeTheme.shouldUseDarkColors ? "#101214" : "#F7F8FA",
    webPreferences: {
      preload: path.join(__dirname,"file-input.cjs"),
      nodeIntegration: false,
      contextIsolation: true,
      sandbox: true
    }
  });

  if (savedState?.maximized) mainWindow.maximize();
  mainWindow.on("close", () => saveWindowState(mainWindow));
  mainWindow.on("closed", () => { mainWindow = null; });

  // Keep DevTools / reload / zoom shortcuts during development; strip the menu
  // only in the packaged app.
  if (app.isPackaged && process.platform !== "darwin") {
    Menu.setApplicationMenu(null);
  }

  await mainWindow.loadURL(`${apiServer.url}/?token=${accessToken}`);

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    try {
      const target = new URL(url);
      if (target.origin === apiServer.url) {
        mainWindow.webContents.downloadURL(url);
      } else if (target.protocol === "https:" || target.protocol === "http:") {
        void shell.openExternal(url);
      }
    } catch {
      // Reject malformed and non-web URLs.
    }
    return { action: "deny" };
  });
  mainWindow.webContents.on("will-navigate", (event, url) => {
    if (!url.startsWith(`${apiServer.url}/`)) event.preventDefault();
  });
}

app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});

app.on("activate", () => {
  if (app.isReady() && BrowserWindow.getAllWindows().length === 0) openWindow();
});

app.on("before-quit", async (event) => {
  if (!apiServer) return;
  event.preventDefault();
  const server = apiServer;
  apiServer = null;
  await server.close();
  app.quit();
});
