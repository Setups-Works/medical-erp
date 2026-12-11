import type { Metadata } from "next";
import { NotificationSettingsScreen } from "@/features/notifications/components/NotificationSettingsScreen";

export const metadata: Metadata = { title: "Notification settings" };

export default function Page() {
  return <NotificationSettingsScreen />;
}
