"use client";

import { useState } from "react";
import { Button, Callout, EmptyState, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useFlags } from "../queries";
import { FlagForm } from "./FlagForm";
import { FlagRow } from "./FlagRow";

/** The flag list with "New flag". Each flag opens inline to change it and to see the businesses with their own setting. */
export function FlagsPanel({ canManage }: { canManage: boolean }) {
  const flags = useFlags();
  const [creating, setCreating] = useState(false);
  const items = flags.data?.items ?? [];

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex items-center justify-between gap-3">
        <p className="text-[12.5px] text-ink-3">A business gets a flag when it has its own setting, else when it is on for everyone, else when it is on early access and the business is on that channel.</p>
        {canManage && !creating && (
          <Button variant="outline" onClick={() => setCreating(true)} data-testid="flag-new">
            New flag
          </Button>
        )}
      </div>
      {creating && <FlagForm mode="create" onDone={() => setCreating(false)} onCancel={() => setCreating(false)} />}
      {flags.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void flags.refetch()}>Try again</Button>}>
          {problemMessage(flags.error, "Couldn't load the feature flags.")}
        </Callout>
      ) : flags.isPending ? (
        <Skeleton className="h-32" />
      ) : items.length === 0 ? (
        <EmptyState title="No feature flags yet." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="flag-list">
          {items.map((f) => (
            <li key={f.code} data-testid={`flag-${f.code}`}>
              <FlagRow flag={f} canManage={canManage} />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
