import type { Metadata } from "next";
import { EmailNotificationsScreen } from "@/features/emailNotifications/components/EmailNotificationsScreen";

export const metadata: Metadata = { title: "Email notifications" };

export default function Page() {
  return <EmailNotificationsScreen />;
}
