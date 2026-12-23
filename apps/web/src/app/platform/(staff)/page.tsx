import type { Metadata } from "next";
import { PlatformDashboardScreen } from "@/features/platform/components/PlatformDashboardScreen";
import { StaffQueue } from "@/features/support/components/StaffQueue";

export const metadata: Metadata = { title: "Platform dashboard" };

export default function Page() {
  return (
    <>
      <PlatformDashboardScreen />
      <StaffQueue />
    </>
  );
}
