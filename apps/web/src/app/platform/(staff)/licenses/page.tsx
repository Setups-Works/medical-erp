import type { Metadata } from "next";
import { LicensesScreen } from "@/features/platform/components/LicensesScreen";

export const metadata: Metadata = { title: "License console" };

export default function Page() {
  return <LicensesScreen />;
}
