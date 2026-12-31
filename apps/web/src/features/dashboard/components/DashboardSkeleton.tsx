import { Skeleton } from "@marunthagam/ui";
import { KpiGrid } from "./KpiGrid";

/** The loading state of a dashboard: as many cell placeholders as the strip will show. Wrap it with `aria-busy`. */
export function DashboardSkeleton({ tiles }: { tiles: number }) {
  return (
    <KpiGrid>
      {Array.from({ length: tiles }, (_, i) => (
        <Skeleton key={i} className="m-3 h-20" />
      ))}
    </KpiGrid>
  );
}
