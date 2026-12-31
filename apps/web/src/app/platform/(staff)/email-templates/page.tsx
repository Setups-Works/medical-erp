import type { Metadata } from "next";
import { EmailTemplatesScreen } from "@/features/platform/components/EmailTemplatesScreen";

export const metadata: Metadata = { title: "Email templates" };

export default function Page() {
  return <EmailTemplatesScreen />;
}
