"use client";

import { useRef } from "react";
import { Button, Callout, Card, Input, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAddPurchaseAttachment, useDownloadPurchaseAttachment, usePurchaseAttachments, useRemovePurchaseAttachment } from "../entryQueries";

/** The supplier's bill (scan or photo) and other papers on a purchase invoice (PUR-10, PLT-24). Types and size come from the business's settings. */
export function PurchaseAttachments({ invoiceId }: { invoiceId: string }) {
  const permissions = usePermissions();
  const list = usePurchaseAttachments(invoiceId);
  const add = useAddPurchaseAttachment(invoiceId);
  const remove = useRemovePurchaseAttachment(invoiceId);
  const download = useDownloadPurchaseAttachment(invoiceId);
  const input = useRef<HTMLInputElement>(null);
  const canChange = permissions.has("purchase.invoice.create");
  const error = add.error ?? remove.error ?? download.error ?? (list.isError ? list.error : null);

  return (
    <Card className="flex flex-col gap-3" data-testid="purchase-attachments">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">Supplier bill and papers</h2>
        {canChange && (
          <>
            <Input ref={input} type="file" accept="application/pdf,image/jpeg,image/png" className="sr-only w-px" tabIndex={-1} aria-label="Attachment file" data-testid="attachment-file" onChange={(e) => { const file = e.target.files?.[0]; if (file) add.mutate({ file, label: "Supplier bill" }); e.target.value = ""; }} />
            <Button type="button" variant="outline" size="sm" loading={add.isPending} onClick={() => input.current?.click()} data-testid="attachment-add">Attach a scan or photo</Button>
          </>
        )}
      </div>
      {error && <Callout tone="critical"><span data-testid="attachment-error">{problemMessage(error, "Couldn't complete that.")}</span></Callout>}
      {list.isPending ? (
        <Skeleton className="h-10" />
      ) : (list.data ?? []).length === 0 ? (
        <p className="text-[13px] text-ink-3">Nothing attached yet.</p>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {(list.data ?? []).map((a) => (
            <li key={a.id} className="flex flex-wrap items-center justify-between gap-2 py-2" data-testid="attachment-row">
              <span className="min-w-0 break-words text-[13.5px] text-ink">{a.label ? `${a.label}: ` : ""}{a.file?.originalName}</span>
              <span className="flex gap-2">
                <Button type="button" variant="ghost" size="sm" onClick={() => download.mutate({ attachmentId: a.id ?? "", name: a.file?.originalName ?? "attachment" })}>Download</Button>
                {canChange && <Button type="button" variant="ghost" size="sm" loading={remove.isPending} onClick={() => remove.mutate(a.id ?? "")}>Remove</Button>}
              </span>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
