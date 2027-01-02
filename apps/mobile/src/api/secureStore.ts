import * as SecureStore from "expo-secure-store";
import { env } from "@/config/env";

/**
 * The phone's Keychain or Keystore: the only place the app may keep a secret. Readable on this phone only, while it is unlocked, and
 * left out of backups. There is no fallback: a phone without it asks for the password every time.
 */
const OPTIONS: SecureStore.SecureStoreOptions = { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY };

/** One at a time, in order: an older session must never be written over a newer one. */
let queue: Promise<unknown> = Promise.resolve();
function inOrder<T>(job: () => Promise<T>): Promise<T> {
  const next = queue.then(job, job);
  queue = next.catch(() => undefined);
  return next;
}

const slot = (name: string) => {
  const key = `marunthagam.${name}.${env.profile}`;
  return {
    read: () => inOrder(() => SecureStore.getItemAsync(key, OPTIONS)),
    write: (value: string) => inOrder(() => SecureStore.setItemAsync(key, value, OPTIONS)),
    remove: () => inOrder(() => SecureStore.deleteItemAsync(key, OPTIONS)),
  };
};

export type Slot = ReturnType<typeof slot>;

/** The signed-in person's session. */
export const secureStore = slot("session");
/** The key of the encrypted database (src/offline/database.ts). It outlives a sign-out: work not sent yet is encrypted with it. */
export const databaseKey = slot("database");
/** The receipt printer used last (src/devices/printer.ts). No secret; it only has to stay on this phone. */
export const printerStore = slot("printer");
/** Whether its person wants pushes on this phone (src/features/alerts/push.ts). No secret either. */
export const pushStore = slot("push");
/** Light, dark or as the phone (src/theme/choice.ts), and the language last seen (src/language/language.ts). No secrets. */
export const themeStore = slot("theme");
export const languageStore = slot("language");
