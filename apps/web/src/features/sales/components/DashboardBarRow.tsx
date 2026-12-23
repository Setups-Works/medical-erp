import { MeterRow } from "@/features/dashboard/components/MeterRow";

/** One row of a wholesale dashboard list. `value` is already formatted by the caller. */
export function DashboardBarRow({ label, note, value, width }: { label: React.ReactNode; note?: string; value: string; width: number }) {
  return <MeterRow label={label} note={note} value={value} width={width} tone="accent" />;
}
