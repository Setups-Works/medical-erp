"use client";

import { forwardRef } from "react";
import { Button, cn, type ButtonProps } from "@marunthagam/ui";
import { initials } from "./initials";

/** Opens the account menu: initials in a circle, with the name and a note beside them when there is room (`row`). */
export const AccountTrigger = forwardRef<HTMLButtonElement, ButtonProps & { name: string; note?: string; row: boolean }>(function AccountTrigger({ name, note, row, className, ...props }, ref) {
  return (
    <Button ref={ref} variant="ghost" size={row ? "md" : "icon"} aria-label={`Account: ${name}`} className={cn(row && "h-auto min-w-0 flex-1 justify-start gap-2 px-1.5 py-1", className)} {...props}>
      <span aria-hidden className="grid size-7 shrink-0 place-items-center rounded-pill bg-sunken text-[11px] font-medium text-ink-2">
        {initials(name)}
      </span>
      {row && (
        <span className="min-w-0 text-left">
          <span className="block truncate text-[12.5px] leading-tight font-medium text-ink">{name}</span>
          {note && <span className="block truncate text-[11.5px] leading-snug font-normal text-ink-4 first-letter:uppercase">{note}</span>}
        </span>
      )}
    </Button>
  );
});
