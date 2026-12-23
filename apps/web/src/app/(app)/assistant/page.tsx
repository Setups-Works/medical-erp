import type { Metadata } from "next";
import { AssistantScreen } from "@/features/assistant/components/AssistantScreen";

export const metadata: Metadata = { title: "Assistant" };

// PAGES.md /assistant (AIA-01): read-only questions over the shop's own data.
export default function Page() {
  return <AssistantScreen />;
}
