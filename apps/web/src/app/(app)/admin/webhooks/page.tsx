import type { Metadata } from "next";
import { WebhooksScreen } from "@/features/developer/components/WebhooksScreen";

export const metadata: Metadata = { title: "Webhooks" };

// PAGES.md /admin/webhooks (ADM-12, INT-05): messages to other programs, and what became of each.
export default function Page() {
  return <WebhooksScreen />;
}
