"use client";

import type { AuditEntry } from "@marunthagam/api-client";
import { Badge, Button, Card, Icon, cn } from "@marunthagam/ui";
import { actionTint, changeRows, formatDateTime } from "../utils";

/**
 * One audit entry: who, when, from where, and its values before and after (masked by the API). Changed fields are
 * marked in words as well as by weight, never by colour alone (DESIGN_LANGUAGE §4).
 */
export function AuditEntryPanel({ entry, onClose, onShowRecord }: { entry: AuditEntry; onClose: () => void; onShowRecord?: () => void }) {
  const rows = changeRows(entry.before, entry.after);
  const both = Boolean(entry.before) && Boolean(entry.after);
  return (
    <Card className="flex flex-col gap-4 p-4 lg:sticky lg:top-[72px]" aria-labelledby="audit-entry-title" data-testid="audit-entry">
      <div className="flex items-start gap-2">
        <div className="min-w-0 flex-1">
          <h2 id="audit-entry-title" className="text-[15px] font-medium text-ink">
            {entry.summary}
          </h2>
          <div className="mt-1.5 flex flex-wrap items-center gap-2">
            <Badge tint={actionTint(entry.action)}>{entry.actionLabel}</Badge>
            <Badge tint="slate">{entry.entityLabel}</Badge>
          </div>
        </div>
        <Button variant="ghost" size="icon" onClick={onClose} aria-label="Close (Esc)">
          <Icon name="x" />
        </Button>
      </div>

      <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-[12.5px]">
        <dt className="text-ink-4">When</dt>
        <dd className="text-ink-2">{formatDateTime(entry.at)}</dd>
        <dt className="text-ink-4">Who</dt>
        <dd className="text-ink-2">{entry.userName ?? "System"}</dd>
        {entry.ip && (
          <>
            <dt className="text-ink-4">From</dt>
            <dd className="font-mono text-ink-2">{entry.ip}</dd>
          </>
        )}
      </dl>

      {rows.length > 0 ? (
        <div className="overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
          <table className="w-full table-fixed text-[12.5px]">
            <thead className="bg-side text-left text-ink-3">
              <tr>
                <th scope="col" className="w-[34%] px-3 py-1.5 font-medium">
                  Field
                </th>
                {both && (
                  <th scope="col" className="px-3 py-1.5 font-medium">
                    Before
                  </th>
                )}
                <th scope="col" className="px-3 py-1.5 font-medium">
                  {entry.after ? (both ? "After" : "Value") : "Before"}
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {rows.map((r) => (
                <tr key={r.key} className={cn(both && !r.changed && "text-ink-4")}>
                  <th scope="row" className="px-3 py-1.5 text-left align-top font-normal text-ink-3">
                    {r.label}
                    {both && r.changed && <span className="sr-only"> (changed)</span>}
                  </th>
                  {both && <td className="break-words px-3 py-1.5 align-top">{r.before}</td>}
                  <td className={cn("break-words px-3 py-1.5 align-top", both && r.changed && "font-medium text-ink")}>{entry.after ? r.after : r.before}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <p className="text-[12.5px] text-ink-3">No field values were recorded for this entry.</p>
      )}

      {onShowRecord && entry.entityId && (
        <Button variant="outline" size="sm" className="self-start" onClick={onShowRecord}>
          <Icon name="search" />
          History of this record
        </Button>
      )}
      <p className="text-[12px] text-ink-4">Passwords and secrets are never shown; contact and ID numbers show only their last digits.</p>
    </Card>
  );
}
