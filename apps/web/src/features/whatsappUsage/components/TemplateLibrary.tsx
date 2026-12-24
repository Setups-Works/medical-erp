"use client";

import Link from "next/link";
import { toast } from "sonner";
import type { WhatsAppLibraryTemplate } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useAddFromLibrary, useWhatsAppLibrary } from "../queries";

/** Ready-made wording for every WhatsApp message Marunthagam sends, grouped by area, to copy into the business's own templates. */
export function TemplateLibrary({ canManage }: { canManage: boolean }) {
  const library = useWhatsAppLibrary();
  const add = useAddFromLibrary();
  const items = library.data ?? [];
  const areas = [...new Set(items.map((t) => t.area ?? ""))];
  const save = (code?: string) =>
    add.mutate(code, {
      onSuccess: () => toast.success(code ? "Template added." : "Templates added."),
      onError: (e) => toast.error(problemMessage(e, "Couldn’t add from the library.")),
    });
  return (
    <section className="flex flex-col gap-3" data-testid="wa-library">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-[14px] font-medium text-ink">Ready-made templates</h2>
          <p className="text-[12.5px] text-ink-3">
            Every message Marunthagam can send. A linked phone can use them at once. For the Cloud API they are added as drafts: register the same words with Meta, then mark them approved.
          </p>
        </div>
        {canManage && items.some((t) => !t.added) && (
          <Button size="sm" variant="ghost" loading={add.isPending && !add.variables} onClick={() => save()} data-testid="wa-library-add-all">
            Add all
          </Button>
        )}
      </div>
      {library.isError && <Callout tone="critical">{problemMessage(library.error, "Couldn’t load the library.")}</Callout>}
      {areas.map((area) => (
        <Card key={area} className="flex flex-col p-4">
          <h3 className="text-[12.5px] text-ink-3">{area}</h3>
          <ul className="divide-y divide-line">
            {items.filter((t) => t.area === area).map((t) => (
              <LibraryRow key={t.code} item={t} canManage={canManage} pending={add.isPending && add.variables === t.code} onAdd={() => save(t.code)} />
            ))}
          </ul>
        </Card>
      ))}
    </section>
  );
}

function LibraryRow({ item, canManage, pending, onAdd }: { item: WhatsAppLibraryTemplate; canManage: boolean; pending: boolean; onAdd: () => void }) {
  return (
    <li className="flex flex-col gap-2 py-3 sm:flex-row sm:items-start sm:justify-between sm:gap-4">
      <div className="flex min-w-0 flex-col gap-1">
        <p className="text-[13.5px] font-medium text-ink">
          {item.usedFor} <span className="font-mono text-[12.5px] font-normal text-ink-3">{item.name}</span>
        </p>
        <p className="text-[13px] break-words text-ink-2">{item.body}</p>
        <p className="text-[12px] text-ink-3">
          Filled in: {item.values}.{item.cloudReady ? "" : " Linked phone only."}{" "}
          <Link href={`${item.usedOn}/`} className="underline">
            {item.automatic ? "Used automatically" : "Then choose its name here"}
          </Link>
        </p>
      </div>
      <div className="shrink-0">
        {item.added ? (
          <Badge>Added</Badge>
        ) : (
          canManage && (
            <Button size="sm" variant="ghost" loading={pending} onClick={onAdd} data-testid={`wa-library-add-${item.code}`}>
              Add
            </Button>
          )
        )}
      </div>
    </li>
  );
}
