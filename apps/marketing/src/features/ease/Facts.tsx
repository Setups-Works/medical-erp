import { Stagger } from "@/components/motion/Stagger";
import { cn } from "@/lib/cn";

const looks = ["bg-green text-paper md:col-span-7", "bg-soft md:col-span-5", "bg-soft md:col-span-5", "bg-green-wash md:col-span-7"];

/** Short titled facts as tiles of uneven width. Reads best in fours. */
export function Facts({ items }: { items: { t: string; d: string }[] }) {
  return (
    <Stagger className="grid gap-4 md:grid-cols-12">
      {items.map((x, i) => (
        <div key={x.t} className={cn("flex min-h-[200px] flex-col justify-between gap-8 rounded-panel p-7 sm:p-9 lg:min-h-[230px]", looks[i % 4])}>
          <h3 className="max-w-[18ch] text-[clamp(1.6rem,2.7vw,2.3rem)] leading-[1.06] tracking-[-0.036em]">{x.t}</h3>
          <p className={cn("max-w-[50ch]", i % 4 === 0 ? "text-mint" : "text-ink-2")}>{x.d}</p>
        </div>
      ))}
    </Stagger>
  );
}
