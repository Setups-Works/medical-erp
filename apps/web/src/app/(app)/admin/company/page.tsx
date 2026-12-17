import type { Metadata } from "next";
import { CompanyProfileScreen } from "@/features/companyProfile/components/CompanyProfileScreen";

export const metadata: Metadata = { title: "Company profile" };

export default function Page() {
  return <CompanyProfileScreen />;
}
