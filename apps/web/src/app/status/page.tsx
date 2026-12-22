import type { Metadata } from "next";
import { StatusScreen } from "@/features/status/components/StatusScreen";

export const metadata: Metadata = { title: "MENO status" };

export default function Page() {
  return <StatusScreen />;
}
