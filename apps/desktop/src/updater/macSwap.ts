import { execFile } from "node:child_process";
import { accessSync, constants, existsSync, mkdtempSync, readdirSync, renameSync, rmSync } from "node:fs";
import { basename, dirname, join } from "node:path";
import { promisify } from "node:util";

/**
 * Updates on a Mac without an Apple certificate. macOS's own updater (Squirrel.Mac) refuses an app that isn't signed by a
 * developer, so the new app, whose download electron-updater has already checked against the release's SHA-512, is unpacked
 * beside the old one and takes its place when the app quits.
 */
const run = promisify(execFile);
const STAGE = ".meno-update-";

/** Electron shows an .asar file as a folder, which then can't be deleted; here it is just a file. */
function removeApp(path: string): void {
  const before = process.noAsar;
  process.noAsar = true;
  try {
    rmSync(path, { recursive: true, force: true });
  } finally {
    process.noAsar = before;
  }
}

/** The .app folder a program inside it belongs to. */
export const bundleOf = (exePath: string): string => dirname(dirname(dirname(exePath)));

/** Signed by a developer: macOS's own updater works, and checks who made the update as well. */
export async function hasDeveloperSignature(bundle: string): Promise<boolean> {
  try {
    const { stderr } = await run("/usr/bin/codesign", ["-d", "--verbose=2", bundle]);
    return /^TeamIdentifier=(?!not set)\S+/m.test(stderr);
  } catch {
    return false;
  }
}

/** False from a disk image, from the temporary place macOS starts a just-downloaded app in, or without the rights. */
export function canReplace(bundle: string): boolean {
  try {
    accessSync(dirname(bundle), constants.W_OK);
    accessSync(bundle, constants.W_OK);
    return true;
  } catch {
    return false;
  }
}

const idOf = async (bundle: string) => (await run("/usr/bin/plutil", ["-extract", "CFBundleIdentifier", "raw", "-o", "-", join(bundle, "Contents", "Info.plist")])).stdout.trim();

/** Unpacks the update beside the app (same disk, so taking its place is one rename) and checks it is whole and is this app. */
export async function unpackBeside(zip: string, bundle: string): Promise<string> {
  clearStages(bundle);
  const stage = mkdtempSync(join(dirname(bundle), STAGE));
  try {
    await run("/usr/bin/ditto", ["-x", "-k", zip, stage]);
    const name = readdirSync(stage).find((n) => n.endsWith(".app"));
    if (!name) throw new Error("no app in the update");
    const next = join(stage, name);
    await run("/usr/bin/codesign", ["--verify", "--deep", "--strict", next]);
    if ((await idOf(next)) !== (await idOf(bundle))) throw new Error("the update is another app");
    return next;
  } catch (e) {
    removeApp(stage);
    throw e;
  }
}

/** The new app takes the old one's place, name included; if it can't, the old one is put back. */
export function swapIn(next: string, bundle: string): boolean {
  const old = join(dirname(next), `old-${basename(bundle)}`);
  try {
    renameSync(bundle, old);
  } catch {
    return false;
  }
  try {
    renameSync(next, bundle);
    return true;
  } catch {
    renameSync(old, bundle);
    return false;
  }
}

/** What an earlier update left beside the app: the replaced version, still in use when it was swapped. */
export function clearStages(bundle: string): void {
  // Never while the app itself is missing: what is left beside it may be the only copy.
  if (!existsSync(bundle)) return;
  try {
    for (const n of readdirSync(dirname(bundle))) if (n.startsWith(STAGE)) removeApp(join(dirname(bundle), n));
  } catch {
    /* tried again at the next start */
  }
}
