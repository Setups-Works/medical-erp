import type { Metadata } from "next";
import { ApiKeysScreen } from "@/features/developer/components/ApiKeysScreen";

export const metadata: Metadata = { title: "API keys" };

// PAGES.md /admin/api-keys (ADM-12, INT-05): keys for other programs, what each may open and how much it is used.
export default function Page() {
  return <ApiKeysScreen />;
}
