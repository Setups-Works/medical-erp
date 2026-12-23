import type { Metadata } from "next";
import { AssistantDocumentsScreen } from "@/features/assistant/components/AssistantDocumentsScreen";

export const metadata: Metadata = { title: "Assistant documents" };

// PAGES.md /admin/assistant/documents (AIA-12): documents the assistant may search.
export default function Page() {
  return <AssistantDocumentsScreen />;
}
