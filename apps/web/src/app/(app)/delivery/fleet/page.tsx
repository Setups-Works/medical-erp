import type { Metadata } from "next";
import { FleetScreen } from "@/features/delivery/components/FleetScreen";

export const metadata: Metadata = { title: "Fleet and riders" };

// PAGES.md /delivery/fleet (DLV-03): riders, vehicles, shifts, delivery areas with their charge, and rider performance.
export default function Page() {
  return <FleetScreen />;
}
