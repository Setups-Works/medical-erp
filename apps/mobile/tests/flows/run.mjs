/**
 * The whole app on the iPhone simulator, in Expo Go, against the made-up server beside this file.
 *   pnpm --filter mobile flows             every flow
 *   pnpm --filter mobile flows sign-in     one of them
 * Needs Maestro (https://docs.maestro.dev) and a started simulator with Expo Go on it. It uses its own ports, so a running `dev` stays.
 * It signs out whoever was signed in to the app in that simulator.
 */
import { spawn } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { startServer } from "./server.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const app = join(here, "../..");
const API = 8096;
const METRO = 8097;
const maestro = process.env.MAESTRO ?? "maestro";

const server = await startServer(API);
const metro = spawn("npx", ["expo", "start", "--go", "--port", String(METRO)], {
  cwd: app,
  detached: true, // So that the bundler's own workers stop with it.
  stdio: ["ignore", "pipe", "inherit"],
  env: { ...process.env, APP_ENV: "local", EXPO_PUBLIC_API_URL: `http://127.0.0.1:${API}`, EXPO_NO_TELEMETRY: "1", CI: "1" },
});
metro.stdout.on("data", (text) => process.env.DEBUG && process.stdout.write(text));
const stop = () => {
  server.close();
  try {
    process.kill(-metro.pid);
  } catch {
    // Already stopped.
  }
};
process.once("exit", stop);
for (const signal of ["SIGINT", "SIGTERM"]) process.once(signal, () => process.exit(1));

/** Ready when the app's code is built: the first time takes longer than a flow waits. */
async function ready() {
  for (let second = 0; second < 90; second++) {
    const up = await fetch(`http://127.0.0.1:${METRO}/status`).then((r) => r.ok, () => false);
    if (up) {
      const manifest = await (await fetch(`http://127.0.0.1:${METRO}/`, { headers: { "expo-platform": "ios", accept: "application/json" } })).json();
      const bundle = await fetch(manifest.launchAsset.url);
      await bundle.arrayBuffer();
      if (!bundle.ok) throw new Error("The app's code does not build. Run `pnpm --filter mobile dev` to see why.");
      return;
    }
    await new Promise((done) => setTimeout(done, 1000));
  }
  throw new Error(`Expo did not start on port ${METRO}.`);
}

await ready();
const names = process.argv.slice(2);
const flows = names.length ? names.map((name) => join(here, `${name}.yaml`)) : [here];
const run = spawn(maestro, ["test", "-e", `APP_LINK=exp://127.0.0.1:${METRO}`, ...flows], {
  stdio: "inherit",
  env: { ...process.env, MAESTRO_CLI_NO_ANALYTICS: "1", MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED: "true" },
});
run.once("error", () => {
  console.error("Maestro was not found. Install it, or set MAESTRO to its path.");
  process.exit(1);
});
run.once("exit", (code) => process.exit(code ?? 1));
