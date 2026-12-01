import type { Metadata } from "next";
import { SaltsScreen } from "@/features/catalog/components/SaltsScreen";

export const metadata: Metadata = { title: "Generic / salt master" };

export default function Page() {
  return <SaltsScreen />;
}
