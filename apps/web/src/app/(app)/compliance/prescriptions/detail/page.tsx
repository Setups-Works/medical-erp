import type { Metadata } from "next";
import { Suspense } from "react";
import { PrescriptionDetailScreen } from "@/features/compliance/components/PrescriptionDetailScreen";

export const metadata: Metadata = { title: "Prescription details" };
export default function Page() { return <Suspense><PrescriptionDetailScreen /></Suspense>; }
