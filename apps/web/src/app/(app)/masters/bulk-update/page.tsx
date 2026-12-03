import type { Metadata } from "next";
import { BulkUpdateScreen } from "@/features/catalog/components/BulkUpdateScreen";

export const metadata: Metadata = { title: "Master bulk update" };

export default function Page() {
  return <BulkUpdateScreen />;
}
