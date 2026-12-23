import type { Metadata } from "next";
import { LicenceRegisterScreen } from "@/features/licenceRegister/components/LicenceRegisterScreen";

export const metadata: Metadata = { title: "Drug licences" };

// PAGES.md /compliance/licences (CMP-05, PTY-04): licence records and expiry.
export default function Page() {
  return <LicenceRegisterScreen />;
}
