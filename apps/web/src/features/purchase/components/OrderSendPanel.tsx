"use client";

import { useState } from "react";
import Link from "next/link";
import type { PurchaseOrderDetail } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, formatDate } from "@marunthagam/ui";
import { SendTextButton } from "@/components/SendTextButton";
import { problemMessage } from "@/lib/problem";
import { useEmailOrder, useOrderEmails } from "../queries";
import { formatStamp, orderText } from "../utils";

/**
 * Send an issued order to its supplier: by email (Marunthagam sends it to the address on the supplier's page, and every
 * attempt is listed) or from the shop's own WhatsApp. On a server without order emails only WhatsApp is offered.
 */
export function OrderSendPanel({ order: o, canManage }: { order: PurchaseOrderDetail; canManage: boolean }) {
  const id = o.id ?? "";
  const emails = useOrderEmails(id);
  const send = useEmailOrder(id);
  const [asking, setAsking] = useState(false);
  const data = emails.data;
  const sent = data?.sent ?? [];
  const again = sent.some((s) => s.status === "SENT");

  return (
    <div className="flex flex-col gap-2" data-testid="po-send">
      <div className="flex flex-wrap gap-2">
        {canManage && data?.supplierEmail && data.emailReady && (
          <Button size="sm" variant="outline" onClick={() => setAsking(true)} loading={send.isPending} data-testid="po-email">
            {again ? "Email it again" : "Email to supplier"}
          </Button>
        )}
        <SendTextButton data-testid="po-drawer-send" message={orderText(o)} />
      </div>
      {data && !data.supplierEmail && (
        <p className="text-[12.5px] text-ink-3">
          To email this order, add an email on{" "}
          <Link href={`/masters/suppliers/detail/?id=${o.supplier?.id ?? ""}`} className="text-ink underline">
            the supplier&rsquo;s page
          </Link>
          .
        </p>
      )}
      {data?.supplierEmail && !data.emailReady && <p className="text-[12.5px] text-ink-3">Email isn&rsquo;t set up on this server yet, so only WhatsApp works.</p>}
      {send.isError && <Callout tone="critical">{problemMessage(send.error, "Couldn't email the order.")}</Callout>}
      {sent.length > 0 && (
        <ul className="flex flex-col gap-1 text-[12.5px] text-ink-3" aria-label="Emails sent" data-testid="po-emails">
          {sent.map((s) => (
            <li key={s.sentAt} className="break-words">{`${s.status === "SENT" ? "Emailed to" : "Could not be emailed to"} ${s.sentTo}, ${formatStamp(s.sentAt)}${s.sentByName ? ` by ${s.sentByName}` : ""}`}</li>
          ))}
        </ul>
      )}
      <ConfirmDialog
        open={asking}
        onOpenChange={setAsking}
        title={`Email ${o.docNo}?`}
        description={`It goes to ${data?.supplierEmail ?? "the supplier"} with the medicines, quantities and rates, dated ${formatDate(o.docDate ?? "")}.${again ? " It was already emailed once." : ""}`}
        confirmLabel="Send email"
        onConfirm={() => {
          setAsking(false);
          send.mutate();
        }}
      />
    </div>
  );
}
