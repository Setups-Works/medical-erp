import type { Metadata } from "next";
import { WhatsAppUsageScreen } from "@/features/whatsappUsage/components/WhatsAppUsageScreen";

export const metadata: Metadata = { title: "WhatsApp usage" };

// PAGES.md /admin/integrations/whatsapp/usage (NTF-08): messages by category, template status, cost and cap.
export default function Page() {
  return <WhatsAppUsageScreen />;
}
