import type { Metadata } from "next";
import { NonMovingScreen } from "@/features/inventory/components/NonMovingScreen";

export const metadata: Metadata = { title: "Dead stock report" };

export default function Page() {
  return <NonMovingScreen deadOnly />;
}
