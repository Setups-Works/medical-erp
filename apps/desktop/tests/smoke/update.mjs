/**
 * Proves that an installed app updates itself, on the system it runs on: installs version 0.9.1, offers it 0.9.2 from a local
 * address, answers "Restart now", and waits until 0.9.2 is in its place and has started. Runs in the Desktop release workflow
 * (it installs an app, so not on your own computer): pnpm --filter desktop exec node tests/smoke/update.mjs
 */
import assert from "node:assert/strict";
import { execFileSync, spawn } from "node:child_process";
import { createReadStream, existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, statSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { basename, dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

if (!process.env.CI) throw new Error("This installs an app. It runs on a GitHub runner only.");
const here = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const require = createRequire(join(here, "package.json"));
const pack = require("./package.json");
const name = pack.build.productName;
const mac = process.platform === "darwin";
const work = mkdtempSync(join(tmpdir(), "marunthagam-update-"));
const seen = [];

const feed = (v) => join(work, v);
const server = createServer((req, res) => {
  const file = join(feed("0.9.2"), basename(decodeURIComponent(new URL(req.url, "http://localhost").pathname)));
  seen.push(basename(file));
  if (!existsSync(file) || !statSync(file).isFile()) return res.writeHead(404).end();
  res.writeHead(200, { "content-length": statSync(file).size });
  createReadStream(file).pipe(res);
});
await new Promise((r) => server.listen(0, "127.0.0.1", r));

const run = (script, args) => execFileSync(process.execPath, [script, ...args], { cwd: here, stdio: "inherit", env: { ...process.env, CSC_IDENTITY_AUTO_DISCOVERY: "false" } });
const compiled = join(here, "dist", "updater", "index.js");

function build(version) {
  // One page is enough: the web app is tested elsewhere.
  mkdirSync(join(work, "web"), { recursive: true });
  writeFileSync(join(work, "web", "index.html"), "<title>Marunthagam</title>");
  const config = {
    ...pack.build,
    extraResources: [{ from: join(work, "web"), to: "web" }],
    publish: { provider: "generic", url: `http://127.0.0.1:${server.address().port}` },
    directories: { ...pack.build.directories, output: feed(version) },
    extraMetadata: { version, menoApiUrl: "https://api.example.test" },
    mac: { ...pack.build.mac, identity: "-", target: [{ target: "zip", arch: [process.arch] }] },
  };
  const file = join(work, `${version}.json`);
  writeFileSync(file, JSON.stringify(config));
  run(join(dirname(require.resolve("electron-builder/package.json")), "cli.js"), ["--publish", "never", "--config", file]);
}

run(join(here, "scripts", "build.mjs"), []);
const original = readFileSync(compiled, "utf8");
// The first version answers its own question; nothing else in it is changed.
const question = /\(win \? electron_1\.dialog\.showMessageBox\(win, opts\) : electron_1\.dialog\.showMessageBox\(opts\)\)/;
assert.match(original, question);
writeFileSync(compiled, original.replace(question, "Promise.resolve({ response: 0 })"));
build("0.9.1");
writeFileSync(compiled, original);
build("0.9.2");

const home = join(work, "installed");
let exe;
let asar;
if (mac) {
  mkdirSync(home);
  const out = readdirSync(feed("0.9.1")).find((n) => n.startsWith("mac"));
  execFileSync("ditto", [join(feed("0.9.1"), out, `${name}.app`), join(home, `${name}.app`)]);
  exe = join(home, `${name}.app`, "Contents", "MacOS", name);
  asar = join(home, `${name}.app`, "Contents", "Resources", "app.asar");
} else {
  // /D must be last and without quotes: that is how NSIS reads it.
  execFileSync(join(feed("0.9.1"), `${name}-Setup-0.9.1.exe`), ["/S", `/D=${home}`], { windowsVerbatimArguments: true });
  exe = join(home, `${name}.exe`);
  asar = join(home, "resources", "app.asar");
}

/** package.json is plain text in the archive. */
const installed = () => (existsSync(asar) ? /"version": ?"(0\.9\.\d)"/.exec(readFileSync(asar, "latin1"))?.[1] : undefined);
const until = async (what, ready, seconds) => {
  for (let i = 0; i < seconds * 2; i += 1) {
    if (ready()) return console.log(`ok  ${what}`);
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error(`Not in ${seconds} s: ${what}. Installed: ${installed()}. Asked for: ${seen.join(", ")}`);
};

await until("0.9.1 is installed", () => installed() === "0.9.1", 60);
const channel = mac ? "latest-mac.yml" : "latest.yml";
const app = spawn(exe, mac ? [`--user-data-dir=${join(work, "data")}`, "--use-mock-keychain"] : [], { stdio: "inherit" });
let quit = false;
app.on("exit", () => (quit = true));
await until("it finds the new version", () => seen.includes(channel), 90);
await until("it restarts to install it", () => quit, 180);
await until("0.9.2 is in its place", () => installed() === "0.9.2", 180);
if (mac) execFileSync("codesign", ["--verify", "--deep", "--strict", join(home, `${name}.app`)]);
await until("0.9.2 has started by itself", () => seen.filter((f) => f === channel).length >= 2, 120);
if (mac) await until("the replaced version is gone", () => readdirSync(home).every((n) => !n.startsWith(".")), 30);
process.exit(0); // The runner ends the app.
