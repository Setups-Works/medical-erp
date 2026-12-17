import { Skeleton } from "@meno/ui";
import { KpiGrid } from "./KpiGrid";

/** The loading state of a dashboard: as many tile placeholders as it will show. Wrap it with `aria-busy`. */
export function DashboardSkeleton({ tiles }: { tiles: number }) {
  return (
    <KpiGrid>
      {Array.from({ length: tiles }, (_, i) => (
        <Skeleton key={i} className="h-28" />
      ))}
    </KpiGrid>
  );
}
