import type { Metadata } from "next";
import { PrescriptionCaptureScreen } from "@/features/compliance/components/PrescriptionCaptureScreen";

export const metadata: Metadata = { title: "Capture prescription" };
export default function Page() { return <PrescriptionCaptureScreen />; }
