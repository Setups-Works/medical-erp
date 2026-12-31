import type { OfflineCatalogueChanges, OfflineExtras, OfflineItem } from "@marunthagam/api-client";
import type { OfflineCopy } from "./types";

/** The offline copy in parts (ADR-0033): only parts whose hash differs travel and are written again. Pure. */
export type HeldPart = { no: number; hash: string; items: OfflineItem[] };

/** What the computer kept: `parts` says how many of the medicines, in order, belong to each part. */
export function readCopy(raw: string | null): { catalogue: OfflineCopy; parts: HeldPart[] } | null {
  if (!raw) return null;
  try {
    const { catalogue, parts } = JSON.parse(raw) as { catalogue: OfflineCopy; parts?: { no: number; hash: string; count: number }[] };
    let at = 0;
    return { catalogue, parts: (parts ?? []).map(({ no, hash, count }) => ({ no, hash, items: (catalogue.items ?? []).slice(at, (at += count)) })) };
  } catch {
    return null;
  }
}

/** Customers and bills come only when they changed: the same hash means the ones held are still right. */
const mergeExtras = (now: OfflineExtras, before: OfflineExtras | undefined): OfflineExtras => ({
  ...now,
  customers: now.customers ?? (now.customersHash && now.customersHash === before?.customersHash ? before.customers : undefined),
  returns: now.returns ?? (now.returnsHash && now.returnsHash === before?.returnsHash ? before.returns : undefined),
});

/** The new copy, and what the computer has to write for it. */
export function mergeCopy(held: readonly HeldPart[], changes: OfflineCatalogueChanges, before?: OfflineExtras) {
  const byNo = new Map(held.map((p) => [p.no, p]));
  for (const p of changes.parts ?? []) {
    if (p.items?.length) byNo.set(p.no!, { no: p.no!, hash: p.hash ?? "", items: p.items });
    else byNo.delete(p.no!);
  }
  const parts = [...byNo.values()].sort((a, b) => a.no - b.no);
  const { items: _none, ...settings } = changes.catalogue!;
  // An older server sends no extras: then nothing that needs them is offered.
  const head = changes.extras ? { ...settings, extras: mergeExtras(changes.extras, before) } : settings;
  return {
    parts,
    catalogue: { ...head, items: parts.flatMap((p) => p.items) } as OfflineCopy,
    change: {
      head: JSON.stringify(head),
      parts: (changes.parts ?? []).map((p) => ({ no: p.no!, hash: p.hash ?? "", items: JSON.stringify(p.items ?? []) })),
      hashes: Object.fromEntries(parts.map((p) => [String(p.no), p.hash])),
      reset: held.length === 0,
    },
  };
}
