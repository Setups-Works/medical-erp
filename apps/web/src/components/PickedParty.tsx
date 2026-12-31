"use client";

import { Button, Kbd } from "@marunthagam/ui";

type Props = { label: string; name: string; code?: string; onChange: () => void; testId: string; children?: React.ReactNode };

/** The customer already chosen on a document, with Change (F3) to pick another. `children`: what they owe, their terms. */
export function PickedParty({ label, name, code, onChange, testId, children }: Props) {
  return (
    <div className="flex flex-col gap-1.5" data-testid={testId}>
      <span className="text-[12.5px] font-medium text-ink-2">{label}</span>
      <div className="flex min-h-9 items-center justify-between gap-2 rounded-ctl pr-1 pl-3 shadow-[inset_0_0_0_1px_var(--line-2)]">
        <span className="min-w-0 truncate text-[14px] font-medium text-ink">
          <span data-testid={`${testId}-name`}>{name}</span>
          {code && <span className="ml-2 font-mono text-[12px] font-normal text-ink-3">{code}</span>}
        </span>
        <Button type="button" variant="ghost" size="sm" onClick={onChange} data-testid={`${testId}-change`}>Change <Kbd>F3</Kbd></Button>
      </div>
      {children}
    </div>
  );
}
