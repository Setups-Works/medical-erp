import type { Metadata } from "next";
import { RemindersScreen } from "@/features/crm/components/RemindersScreen";

export const metadata: Metadata = { title: "Reminders" };

export default function Page() {
  return <RemindersScreen />;
}
