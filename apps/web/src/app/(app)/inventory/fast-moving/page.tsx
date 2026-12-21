import type { Metadata } from "next";
import { FastMovingScreen } from "@/features/inventory/components/FastMovingScreen";

export const metadata: Metadata = { title: "Fast-moving stock" };

export default function Page() {
  return <FastMovingScreen />;
}
