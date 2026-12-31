"use client";

import { Button, Callout, Dialog, DialogContent, Skeleton } from "@marunthagam/ui";
import { itemHref } from "@/features/catalog/utils";
import { problemMessage } from "@/lib/problem";
import { useUnknownBarcode } from "../queries";

const addHref = (code: string, reference?: string) => `/masters/items/new/?barcode=${encodeURIComponent(code)}${reference ? `&reference=${encodeURIComponent(reference)}` : ""}`;
const link = "font-medium text-ink underline underline-offset-2";

/** CAT-22: a scan no medicine answers to. Adding it opens in another tab, so the bill on this one is never lost or blocked. */
export function UnknownBarcodeDialog({ code, canAdd, onClose, onClosed }: { code: string; canAdd: boolean; onClose: () => void; onClosed: () => void }) {
  const found = useUnknownBarcode(code);
  const hits = found.data?.suggestions ?? [];
  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        title="This barcode isn't in your medicine list"
        description={<>Scanned <span className="font-mono">{code}</span></>}
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
        footer={<Button variant="outline" autoFocus onClick={onClose} data-testid="pos-unknown-close">Continue billing</Button>}
      >
        <div className="flex flex-col gap-3 text-[13.5px] text-ink-2" data-testid="pos-unknown">
          {found.isPending ? <Skeleton className="h-16" /> : found.isError ? (
            <Callout tone="warning">{problemMessage(found.error, "Couldn't look the barcode up.")}</Callout>
          ) : (
            <>
              {found.data.inactiveItemId && (
                <Callout tone="info">
                  It belongs to {found.data.inactiveItemName}, which is switched off. <a className={link} href={itemHref(found.data.inactiveItemId)} target="_blank" rel="noreferrer">Open it</a> to switch it on again.
                </Callout>
              )}
              {hits.length > 0 && (
                <ul aria-label="Found in the medicine reference" className="divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
                  {hits.map((h) => (
                    <li key={h.referenceId} className="flex items-start justify-between gap-3 px-3.5 py-2.5" data-testid="pos-unknown-hit">
                      <span className="min-w-0"><span className="block text-ink">{h.name}</span><span className="block text-[12px] text-ink-3">{[h.composition, h.packaging, h.manufacturer].filter(Boolean).join(" · ")}</span></span>
                      {canAdd && <a className={`${link} shrink-0`} href={addHref(code, h.referenceId)} target="_blank" rel="noreferrer">Add this</a>}
                    </li>
                  ))}
                </ul>
              )}
              {hits.length === 0 && !found.data.inactiveItemId && <p>{found.data.referenceAvailable ? "The medicine reference doesn't know it either." : "The medicine reference isn't available now."}</p>}
            </>
          )}
          {canAdd ? <a className={link} href={addHref(code)} target="_blank" rel="noreferrer" data-testid="pos-unknown-add">Add a medicine with this barcode</a> : <p className="text-ink-3">Ask the owner or a pharmacist to add it. You can search by name meanwhile.</p>}
        </div>
      </DialogContent>
    </Dialog>
  );
}
