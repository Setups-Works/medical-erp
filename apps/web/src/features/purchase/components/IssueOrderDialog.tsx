"use client";

import { toast } from "sonner";
import { ConfirmDialog } from "@meno/ui";
import { useIssueOrder } from "../queries";
import { orderErrorMessage } from "../utils";
import type { OrderRef } from "./CancelOrderDialog";

/** Confirm issuing a draft under the version the person saw (If-Match). `error` is shown inside the dialog; a stale answer keeps it open so the message is read. */
export function IssueOrderDialog({ order, error, onError, onClose }: { order: OrderRef | null; error: string | null; onError: (message: string | null) => void; onClose: () => void }) {
  const issue = useIssueOrder();
  return (
    <ConfirmDialog
      open={order !== null}
      onOpenChange={(o) => !o && onClose()}
      title={`Issue ${order?.docNo ?? "this order"}?`}
      description={
        <>
          {error && <span className="mb-2 block text-critical" data-testid="po-issue-error">{error}</span>}
          The order is marked Issued, ready to send to the supplier. A draft can&rsquo;t be edited yet, so check it first. Sending it by email or WhatsApp is not built yet.
        </>
      }
      confirmLabel="Issue order"
      pending={issue.isPending}
      onConfirm={async () => {
        if (!order) return;
        try {
          await issue.mutateAsync({ id: order.id, version: order.version });
          toast.success(`Purchase order ${order.docNo} issued.`);
          onError(null);
          onClose();
        } catch (e) {
          onError(orderErrorMessage(e, "Couldn't issue the order. Try again."));
        }
      }}
    />
  );
}
