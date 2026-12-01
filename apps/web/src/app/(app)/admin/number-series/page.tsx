import type { Metadata } from "next";
import { NumberSeriesScreen } from "@/features/admin/components/NumberSeriesScreen";

export const metadata: Metadata = { title: "Number series" };

export default function Page() {
  return <NumberSeriesScreen />;
}
