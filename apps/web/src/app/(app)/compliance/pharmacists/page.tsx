import type { Metadata } from "next";
import { PharmacistsScreen } from "@/features/compliance/components/PharmacistsScreen";

export const metadata: Metadata = { title: "Pharmacist details" };

export default function Page() {
  return <PharmacistsScreen />;
}
