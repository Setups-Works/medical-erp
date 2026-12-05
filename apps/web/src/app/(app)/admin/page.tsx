import type { Metadata } from "next";
import { SettingsHomeScreen } from "@/features/settings/components/SettingsHomeScreen";

export const metadata: Metadata = { title: "Settings" };

export default function Page() {
  return <SettingsHomeScreen />;
}
