import type { Metadata } from "next";
import { HealthScreen } from "@/features/health/components/HealthScreen";

export const metadata: Metadata = { title: "Tenant health" };

export default function Page() {
  return <HealthScreen />;
}
