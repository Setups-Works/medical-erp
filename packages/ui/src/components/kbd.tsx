"use client";

import { cn } from "../cn";
import { useKeyText } from "./useKeyText";

/** One key or combination as a small badge. A text child is shown with this computer's key names. */
export function Kbd({ children, className }: { children: React.ReactNode; className?: string }) {
  const keys = useKeyText();
  return (
    <kbd className={cn("inline-flex h-5 min-w-5 items-center justify-center rounded-xs px-1 font-mono text-[11px] text-ink-3 shadow-[inset_0_0_0_1px_var(--line-2)]", className)}>
      {typeof children === "string" ? keys(children) : children}
    </kbd>
  );
}
