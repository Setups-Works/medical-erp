import type { Metadata } from "next";
import { ReturnInspectionScreen } from "@/features/returns/components/ReturnInspectionScreen";

export const metadata: Metadata = { title: "Return inspection" };

export default function Page() {
  return <ReturnInspectionScreen />;
}
