import { Stagger } from "@/components/motion/Stagger";
import { Tag } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";
import type { Feature } from "@/content/modules";

/** A module's features as cards. */
export function FeatureList({ features }: { features: Feature[] }) {
  const n = features.length;
  return (
    <Stagger className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
      {features.map((f, i) => (
        <div key={f.t} className={cn("flex flex-col rounded-card bg-paper p-6 transition-colors duration-300 sm:min-h-[172px]", i === n - 1 && [n % 2 && "sm:max-lg:col-span-2", n % 3 === 1 && "lg:col-span-3 lg:min-h-0", n % 3 === 2 && "lg:col-span-2"].filter(Boolean).join(" "))}>
          <h3 className="flex items-start justify-between gap-3 text-[20px] leading-[1.2] tracking-[-0.022em]">{f.t}{f.planned && <Tag tone="amber">Planned</Tag>}</h3>
          <p className="mt-2 text-[16px] leading-[1.5] text-ink-2">{f.d}</p>
        </div>
      ))}
    </Stagger>
  );
}
