import type { Metadata } from "next";
import { ChequeManagementScreen } from "@/features/cheques/components/ChequeManagementScreen";

export const metadata: Metadata = { title: "Cheque management" };

// PAGES.md /finance/cheques (ACC-16): cheque books, leaf printing, the issued-cheque register.
export default function Page() {
  return <ChequeManagementScreen />;
}
