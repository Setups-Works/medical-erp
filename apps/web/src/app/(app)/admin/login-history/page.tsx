import type { Metadata } from "next";
import { LoginHistoryScreen } from "@/features/admin/components/LoginHistoryScreen";

export const metadata: Metadata = { title: "Login history" };

export default function Page() {
  return <LoginHistoryScreen />;
}
