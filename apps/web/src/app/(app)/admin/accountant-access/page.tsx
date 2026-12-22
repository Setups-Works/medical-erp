import type { Metadata } from "next";
import { AccountantAccessScreen } from "@/features/accountantAccess/components/AccountantAccessScreen";

export const metadata: Metadata = { title: "Accountant access" };

// PAGES.md /admin/accountant-access (PLT-27): outside accountant, read-only, time-boxed, every view recorded.
export default function Page() {
  return <AccountantAccessScreen />;
}
