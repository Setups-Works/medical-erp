"use client";

import { useState } from "react";
import { Button, Callout } from "@marunthagam/ui";

/** A secret, shown the one time it exists. */
export function SecretNotice({ title, rows, note, onDone }: { title: string; rows: { label: string; value: string; testId?: string }[]; note?: string; onDone: () => void }) {
  const [copied, setCopied] = useState<string | null>(null);
  return (
    <Callout tone="warning" title={title}>
      <dl className="flex flex-col gap-2" data-testid="secret-notice">
        {rows.map((r) => (
          <div key={r.label} className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <div className="min-w-0 flex-1">
              <dt className="text-[12.5px] text-ink-3">{r.label}</dt>
              <dd className="break-all font-mono text-[13px] text-ink" translate="no" data-testid={r.testId}>{r.value}</dd>
            </div>
            <Button type="button" size="sm" variant="outline" aria-label={`Copy ${r.label}`} onClick={() => void navigator.clipboard.writeText(r.value).then(() => setCopied(r.label))}>
              {copied === r.label ? "Copied" : "Copy"}
            </Button>
          </div>
        ))}
      </dl>
      {note && <p className="mt-2 text-[12.5px]">{note}</p>}
      <Button type="button" size="sm" className="mt-3" onClick={onDone}>I have saved it</Button>
    </Callout>
  );
}
