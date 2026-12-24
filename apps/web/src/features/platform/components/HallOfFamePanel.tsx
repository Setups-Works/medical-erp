"use client";

import { useState } from "react";
import { Badge, Button, formatDate } from "@marunthagam/ui";
import { useDisclosureCredits } from "../disclosureQueries";
import { useSecurityOptions } from "../securityQueries";
import { DisclosureCreditForm } from "./DisclosureCreditForm";
import { ListState, SeverityBadge } from "./SecurityPart";

/** SEC-16: who reported a vulnerability, and who is thanked on the public /security/disclosure page. Entries are never deleted: unpublish. */
export function HallOfFamePanel({ canManage }: { canManage: boolean }) {
  const options = useSecurityOptions();
  const credits = useDisclosureCredits();
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<string | null>(null);
  const items = credits.data?.items ?? [];

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex items-center justify-between gap-3">
        <p className="text-[12.5px] text-ink-3">People who reported a vulnerability. Only a fixed issue, with the reporter&rsquo;s agreement, is shown on the public page.</p>
        {canManage && !creating && (
          <Button variant="outline" onClick={() => setCreating(true)} data-testid="credit-new">
            Record a reporter
          </Button>
        )}
      </div>
      {creating && <DisclosureCreditForm options={options.data} onDone={() => setCreating(false)} />}
      <ListState query={credits} isEmpty={items.length === 0} emptyTitle="No reporters recorded yet.">
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="credit-list">
          {items.map((c) => (
            <li key={`${c.id}-${c.version}`} className="px-4 py-3" data-testid="credit-row">
              {editing === c.id ? (
                <DisclosureCreditForm credit={c} options={options.data} onDone={() => setEditing(null)} />
              ) : (
                <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
                  <div className="min-w-0 flex-1 basis-64">
                    <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
                      <span className="font-medium">{c.reporterName}</span>
                      <SeverityBadge code={c.severity} />
                      <Badge tint={c.published ? "green" : "slate"}>{c.published ? "On the public page" : "Not published"}</Badge>
                    </p>
                    <p className="mt-0.5 text-[12.5px] text-ink-3">{c.title}</p>
                    <p className="mt-0.5 text-[12px] text-ink-3">
                      Reported {formatDate(c.reportedOn)}
                      {c.fixedOn ? ` · fixed ${formatDate(c.fixedOn)}` : " · not fixed yet"}
                    </p>
                  </div>
                  {canManage && (
                    <Button variant="outline" size="sm" onClick={() => setEditing(c.id ?? "")} data-testid={`credit-edit-${c.id}`}>
                      Change
                    </Button>
                  )}
                </div>
              )}
            </li>
          ))}
        </ul>
      </ListState>
    </div>
  );
}
