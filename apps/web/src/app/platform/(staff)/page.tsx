import type { Metadata } from "next";
import { PlatformDashboardScreen } from "@/features/platform/components/PlatformDashboardScreen";

export const metadata: Metadata = { title: "Platform dashboard" };

export default function Page() {
  return <PlatformDashboardScreen />;
}
