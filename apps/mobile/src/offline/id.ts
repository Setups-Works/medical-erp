import { getRandomValues } from "expo-crypto";
import { useState } from "react";

/** A document's id made on the phone (UUIDv7: later ids sort later). It is also the Idempotency-Key, so the server saves it once. */
export function newId(now = Date.now()): string {
  const b = getRandomValues(new Uint8Array(16));
  let ms = now;
  for (let i = 5; i >= 0; i--) {
    b[i] = ms % 256;
    ms = Math.floor(ms / 256);
  }
  b[6] = (b[6]! & 0x0f) | 0x70;
  b[8] = (b[8]! & 0x3f) | 0x80;
  const hex = Array.from(b, (n) => n.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

/**
 * The id of the document a screen is making: the same on every tap and every retry. `renew()` after it is saved, for the next one.
 * Use it for a write that needs a connection too, as `idempotencyKey`.
 */
export function useDocumentId() {
  const [id, setId] = useState(() => newId());
  return { id, renew: () => setId(newId()) };
}
