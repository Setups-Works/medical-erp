import type { Metadata } from "next";
import { AssistantSettingsScreen } from "@/features/assistant/components/AssistantSettingsScreen";

export const metadata: Metadata = { title: "Assistant settings" };

// PAGES.md /admin/assistant (AIA-08, AIA-10, AIA-11): notice and switch, limits, usage.
export default function Page() {
  return <AssistantSettingsScreen />;
}
