import type { Metadata } from "next";
import { NonMovingScreen } from "@/features/inventory/components/NonMovingScreen";

export const metadata: Metadata = { title: "Non-moving stock" };

export default function Page() {
  return <NonMovingScreen />;
}
