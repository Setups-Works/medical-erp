import type { Metadata } from "next";
import { WhatsAppScreen } from "@/features/crm/components/WhatsAppScreen";

export const metadata: Metadata = { title: "WhatsApp" };

export default function Page() {
  return <WhatsAppScreen />;
}
