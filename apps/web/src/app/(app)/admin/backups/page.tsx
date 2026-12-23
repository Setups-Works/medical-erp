import type { Metadata } from "next";
import { BackupsScreen } from "@/features/dataResidency/BackupsScreen";

export const metadata: Metadata = { title: "Backup management" };

export default function Page() {
  return <BackupsScreen />;
}
