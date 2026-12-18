import type { Metadata } from "next";
import { ScheduleRegisterScreen } from "@/features/compliance/components/ScheduleRegisterScreen";

export const metadata: Metadata = { title: "Statutory registers" };

export default function Page() {
  return (
    <ScheduleRegisterScreen
      title="Statutory registers"
      description="Configured schedule entries from captured prescriptions, printable and downloadable as CSV."
    />
  );
}
