import { cn } from "./cn";

const TONES = { ok: "text-success", warn: "text-warning", crit: "text-critical", muted: "text-ink-3" } as const;

export type StatusTone = keyof typeof TONES;

/** A status in a dashboard card: a dot and its words, so colour is never the only signal. */
export function StatusText({ tone, children }: { tone: StatusTone; children: React.ReactNode }) {
  return (
    <span className={cn("inline-flex items-center gap-1.5 text-[12.5px] whitespace-nowrap", TONES[tone])}>
      <i aria-hidden="true" className="size-1.5 rounded-pill bg-current" />
      {children}
    </span>
  );
}
