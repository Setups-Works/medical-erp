import type { UnitConversionChain } from "@marunthagam/api-client";
import { Card } from "@marunthagam/ui";

/** Each chain written out, largest unit first: "Box → Strip → Tablet", then "1 Box = 100 Tablet". */
export function UnitConversionChains({ chains }: { chains: UnitConversionChain[] }) {
  if (chains.length === 0) return null;
  return (
    <div className="grid gap-3 md:grid-cols-2" data-testid="conversion-chains">
      {chains.map((c, i) => {
        const units = c.units ?? [];
        const first = units[0];
        const last = units[units.length - 1];
        return (
          <Card key={i} className="flex flex-col gap-1.5" data-testid="conversion-chain">
            <p className="text-[14px] font-medium text-ink">{units.map((u) => u.name).join(" → ")}</p>
            <p className="font-mono text-[12.5px] text-ink-2">
              1 {first?.name} = {c.total} {last?.name}
            </p>
          </Card>
        );
      })}
    </div>
  );
}
