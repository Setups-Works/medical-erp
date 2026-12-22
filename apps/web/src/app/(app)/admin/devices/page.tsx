import type { Metadata } from "next";
import { DevicesScreen } from "@/features/devices/components/DevicesScreen";

export const metadata: Metadata = { title: "Device management" };

export default function Page() {
  return <DevicesScreen />;
}
