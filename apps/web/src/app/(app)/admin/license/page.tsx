import type { Metadata } from "next";
import { LicenseScreen } from "@/features/subscription/components/LicenseScreen";

export const metadata: Metadata = { title: "License" };

export default function Page() {
  return <LicenseScreen />;
}
