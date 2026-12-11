import type { Metadata } from "next";
import { DoctorsScreen } from "@/features/compliance/components/DoctorsScreen";

export const metadata: Metadata = { title: "Doctors" };

export default function Page() {
  return <DoctorsScreen />;
}
