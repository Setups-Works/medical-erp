"use client";

import { toast } from "sonner";
import { ConfirmDialog } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEndConnection } from "../queries";

export type LinkRef = { id: string; version: number; name: string; /** A code nobody has used yet. */ invite?: boolean };

export function EndLinkDialog({ link, onClose }: { link: LinkRef | null; onClose: () => void }) {
  const end = useEndConnection();
  return (
    <ConfirmDialog
      open={link !== null}
      onOpenChange={(o) => !o && onClose()}
      title={link?.invite ? `Cancel the code for ${link.name}?` : `End online ordering with ${link?.name ?? ""}?`}
      description={link?.invite ? "The code stops working. You can make a new one any time." : "No new orders can be sent. Orders already sent stay with the distributor. To start again you need a new code."}
      confirmLabel={link?.invite ? "Cancel code" : "End link"}
      cancelLabel="Keep it"
      tone="destructive"
      pending={end.isPending}
      onConfirm={() =>
        link &&
        end.mutate(link, {
          onSuccess: () => toast.success(link.invite ? "Code cancelled." : "Link ended."),
          onError: (e) => toast.error(problemMessage(e, "Couldn't end the link.")),
          onSettled: onClose,
        })
      }
    />
  );
}
