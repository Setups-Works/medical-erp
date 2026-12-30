"use client";

import { useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Skeleton } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useCardTerminals } from "../cardTerminalQueries";
import { CardTerminalForm } from "./CardTerminalForm";

/** The card machines of the person's branches. The counter offers the ones in use when a bill is paid by card. */
export function CardTerminalsSection({ canManage }: { canManage: boolean }) {
  const terminals = useCardTerminals();
  const [open, setOpen] = useState<string | null>(null);
  const list = terminals.data?.items ?? [];
  const editing = list.find((t) => t.id === open);
  const branches = (terminals.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }));

  // The website can be a version ahead of the server.
  if (isApiError(terminals.error) && terminals.error.status === 404) return <p className="text-[13px] text-ink-3">Card machines can be added after the next server update.</p>;

  return (
    <div className="flex flex-col gap-3" data-testid="card-terminals">
      {canManage && terminals.data && (
        <Button className="self-start sm:self-end" onClick={() => setOpen("new")} data-testid="add-terminal">
          Add card machine
        </Button>
      )}
      <FormSheet open={open !== null} title={editing ? "Edit card machine" : "Add card machine"} onClose={() => setOpen(null)}>
        {(editing || open === "new") && <CardTerminalForm key={open} terminal={editing} branches={branches} onDone={() => setOpen(null)} />}
      </FormSheet>

      {terminals.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void terminals.refetch()}>Try again</Button>}>
          {problemMessage(terminals.error, "Couldn't load the card machines.")}
        </Callout>
      ) : terminals.isPending ? (
        <Skeleton className="h-20" />
      ) : list.length === 0 ? (
        <EmptyState title="No card machines yet." action={<p className="max-w-sm text-[12.5px] text-ink-3">Add each machine to see what it took when you close the shift. Card numbers are never kept.</p>} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {list.map((t) => (
            <li key={t.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-3" data-testid="terminal-row">
              <span className={t.active ? "min-w-0 flex-1 text-ink" : "min-w-0 flex-1 text-ink-3"}>
                <span className="block truncate font-medium">{t.name}</span>
                <span className="block text-[12.5px] text-ink-3">
                  {[t.branchName, t.provider].filter(Boolean).join(" · ")}
                  {t.terminalCode && <> · <span className="font-mono">{t.terminalCode}</span></>}
                </span>
              </span>
              {!t.active && <Badge tint="amber">Switched off</Badge>}
              {canManage && (
                <Button variant="outline" size="sm" onClick={() => setOpen(t.id ?? null)} aria-label={`Edit ${t.name}`} data-testid="terminal-edit">
                  Edit
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
