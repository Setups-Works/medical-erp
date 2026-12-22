import type { Metadata } from "next";
import { SmsScreen } from "@/features/sms/components/SmsScreen";

export const metadata: Metadata = { title: "SMS integration" };

// PAGES.md /admin/integrations/sms (NTF-04): the DLT sender, registered templates, a test send and recent results.
export default function Page() {
  return <SmsScreen />;
}
