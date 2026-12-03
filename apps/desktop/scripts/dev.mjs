// Dev: run `pnpm dev:web` in another terminal (port 3000), then this loads it inside Electron.
import { spawn } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const run = (cmd, args, env = {}) =>
  new Promise((res, rej) => spawn(cmd, args, { cwd: root, stdio: "inherit", env: { ...process.env, ...env } }).on("exit", (c) => (c === 0 ? res() : rej(new Error(`${cmd} exited ${c}`)))));
await run(process.execPath, [join(root, "scripts", "build.mjs")]);
await run(join(root, "node_modules", ".bin", "electron"), ["."], { MENO_DESKTOP_DEV_URL: process.env.MENO_DESKTOP_DEV_URL ?? "http://localhost:3000" });
