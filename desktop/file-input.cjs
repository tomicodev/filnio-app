const {contextBridge, ipcRenderer, webUtils} = require("electron");
if (process.isMainFrame) {
  contextBridge.exposeInMainWorld("filnioFiles", {
    pickFolders: () => ipcRenderer.invoke('filnio-pick-folders'),
    pathForFile: file => webUtils.getPathForFile(file),
    thumbnail: file => ipcRenderer.invoke("filnio-file-thumbnail", file),
    dragOut: files => ipcRenderer.send("filnio-drag-out",files)
  });
}
