import * as SecureStore from "expo-secure-store";
import { env } from "@/config/env";

/**
 * The phone's Keychain or Keystore: the only place the app may keep a secret. Readable on this phone only, while it is unlocked, and
 * left out of backups. There is no fallback: a phone without it asks for the password every time.
 */
const KEY = `marunthagam.session.${env.profile}`;
const OPTIONS: SecureStore.SecureStoreOptions = { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY };

/** One at a time, in order: an older session must never be written over a newer one. */
let queue: Promise<unknown> = Promise.resolve();
function inOrder<T>(job: () => Promise<T>): Promise<T> {
  const next = queue.then(job, job);
  queue = next.catch(() => undefined);
  return next;
}

export const secureStore = {
  read: () => inOrder(() => SecureStore.getItemAsync(KEY, OPTIONS)),
  write: (value: string) => inOrder(() => SecureStore.setItemAsync(KEY, value, OPTIONS)),
  remove: () => inOrder(() => SecureStore.deleteItemAsync(KEY, OPTIONS)),
};
