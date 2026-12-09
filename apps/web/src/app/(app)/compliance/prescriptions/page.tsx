import type { Metadata } from "next";
import { PrescriptionListScreen } from "@/features/compliance/components/PrescriptionListScreen";

export const metadata: Metadata = { title: "Prescription records" };
export default function Page() { return <PrescriptionListScreen />; }
