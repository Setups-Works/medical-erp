import type { Metadata } from "next";
import { DataHealthScreen } from "@/features/admin/components/DataHealthScreen";

export const metadata: Metadata = { title: "Data health" };

export default function Page() {
  return <DataHealthScreen />;
}
