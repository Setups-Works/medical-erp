import { Suspense } from "react";
import { PrescriptionDetailScreen } from "@/features/compliance/components/PrescriptionDetailScreen";

export default function Page() { return <Suspense><PrescriptionDetailScreen attachmentsOnly /></Suspense>; }
