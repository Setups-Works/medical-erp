import type { Metadata } from "next";
import { RetentionScreen } from "@/features/admin/components/RetentionScreen";

export const metadata: Metadata = { title: "Data retention" };

export default function Page() {
  return <RetentionScreen />;
}
