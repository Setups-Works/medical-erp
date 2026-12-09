import type { Metadata } from "next";
import { FirmsScreen } from "@/features/firms/components/FirmsScreen";

export const metadata: Metadata = { title: "Firms" };

export default function Page() {
  return <FirmsScreen />;
}
