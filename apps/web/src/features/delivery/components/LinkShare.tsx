"use client";

import { Button, Callout } from "@marunthagam/ui";
import { toast } from "sonner";
import { problemMessage } from "@/lib/problem";
import { useMakeLink } from "../trackingQueries";

/** Makes a private link and offers to copy it or send it from the shop's own WhatsApp. */
export function LinkShare({ kind, id, label, message }: { kind: "order" | "rider"; id: string; label: string; message: string }) {
  const make = useMakeLink();
  const url = make.data?.url ?? "";
  const copy = () => navigator.clipboard.writeText(url).then(() => toast.success("Link copied."), () => toast.error("Couldn’t copy. Select the link and copy it."));
  return (
    <>
      {!url && <Button size="sm" variant="ghost" loading={make.isPending} onClick={() => make.mutate({ kind, id })}>{label}</Button>}
      {make.isError && <Callout tone="critical" className="basis-full">{problemMessage(make.error, "Couldn’t make the link.")}</Callout>}
      {url && (
        <div className="flex basis-full flex-wrap items-center gap-2" data-testid="link-share">
          <span className="min-w-0 basis-full select-all break-all font-mono text-[12px] text-ink-2" translate="no">{url}</span>
          <Button size="sm" variant="outline" onClick={copy}>Copy link</Button>
          <Button size="sm" variant="outline" onClick={() => window.open(`https://wa.me/91${make.data?.phone ?? ""}?text=${encodeURIComponent(`${message} ${url}`)}`, "_blank", "noopener,noreferrer")}>Send on WhatsApp</Button>
        </div>
      )}
    </>
  );
}
