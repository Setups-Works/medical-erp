import { Icon, type IconName } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";

type List = { t: string; items: readonly string[]; icon?: IconName };

/** Two large panels side by side, such as "works" and "waits". */
export function TwoLists({ a, b }: { a: List; b: List }) {
  return (
    <div className="grid gap-4 md:grid-cols-2">
      {[a, b].map((l, i) => (
        <div key={l.t} className={cn("rounded-panel p-7 sm:p-10", i ? "bg-soft" : "bg-green text-paper")}>
          <h3 className="text-[clamp(1.5rem,2.5vw,2.1rem)] leading-tight tracking-[-0.034em]">{l.t}</h3>
          <ul className="mt-6">{l.items.map((x) => <li key={x} className={cn("flex items-center gap-4 border-t py-3.5 text-[18px]", i ? "border-line text-ink-2" : "border-paper/20")}><Icon name={l.icon ?? (i ? "lock" : "check")} className={cn("size-6 shrink-0", i ? "text-ink-3" : "text-mint")} />{x}</li>)}</ul>
        </div>
      ))}
    </div>
  );
}
