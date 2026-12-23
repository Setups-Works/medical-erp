import type { Metadata } from "next";
import { Suspense } from "react";
import { PatientHistoryScreen } from "@/features/patientHistory/components/PatientHistoryScreen";

export const metadata: Metadata = { title: "Patient history" };

// PAGES.md route /compliance/patients/[id]; served as /compliance/patients/detail?id= (static export, ADR-0003). id is the retail customer.
export default function Page() {
  return (
    <Suspense>
      <PatientHistoryScreen />
    </Suspense>
  );
}
