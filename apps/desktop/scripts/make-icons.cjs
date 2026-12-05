// Renders resources/icons/icon.svg to icon.png (1024) and icon.icns. Run: electron scripts/make-icons.cjs (macOS: needs iconutil).
const { app, BrowserWindow } = require("electron");
const { execFileSync } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");

const dir = path.join(__dirname, "..", "resources", "icons");
app.disableHardwareAcceleration();
app.whenReady().then(async () => {
  const svg = fs.readFileSync(path.join(dir, "icon.svg"), "utf8");
  const win = new BrowserWindow({ width: 1024, height: 1024, show: false, transparent: true, frame: false, useContentSize: true, webPreferences: { offscreen: true } });
  await win.loadURL("data:text/html," + encodeURIComponent(`<style>html,body{margin:0;background:transparent}svg{display:block;width:1024px;height:1024px}</style>${svg}`));
  await new Promise((r) => setTimeout(r, 300));
  const png = (await win.webContents.capturePage()).resize({ width: 1024, height: 1024 }).toPNG();
  fs.writeFileSync(path.join(dir, "icon.png"), png);
  const set = path.join(dir, "icon.iconset");
  fs.mkdirSync(set, { recursive: true });
  for (const s of [16, 32, 128, 256, 512]) {
    for (const [scale, suffix] of [[1, ""], [2, "@2x"]]) {
      const px = s * scale;
      fs.writeFileSync(path.join(set, `icon_${s}x${s}${suffix}.png`), require("electron").nativeImage.createFromBuffer(png).resize({ width: px, height: px, quality: "best" }).toPNG());
    }
  }
  execFileSync("iconutil", ["-c", "icns", set, "-o", path.join(dir, "icon.icns")]);
  fs.rmSync(set, { recursive: true });
  app.quit();
});
