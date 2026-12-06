import type { Metadata } from "next";
import { AddMedicineScreen } from "@/features/catalog/components/AddMedicineScreen";

export const metadata: Metadata = { title: "Add medicine" };

export default function Page() {
  return <AddMedicineScreen />;
}
