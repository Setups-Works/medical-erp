import { cn } from "@/lib/cn";

/** One or more keys drawn as key caps. */
export function Kbd({ keys, className }: { keys: readonly string[]; className?: string }) {
  return <span className="inline-flex shrink-0 gap-1.5">{keys.map((k) => <kbd key={k} className={cn("grid h-9 min-w-9 place-items-center rounded-[10px] border border-line bg-paper px-2.5 font-sans text-[15px] font-medium whitespace-nowrap text-ink shadow-[0_2px_0_var(--color-line)]", className)}>{k}</kbd>)}</span>;
}
