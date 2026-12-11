import type { Metadata } from "next";
import { PrintingSettingsScreen } from "@/features/devices/components/PrintingSettingsScreen";

export const metadata: Metadata = { title: "Printer settings" };

export default function Page() {
  return <PrintingSettingsScreen />;
}
