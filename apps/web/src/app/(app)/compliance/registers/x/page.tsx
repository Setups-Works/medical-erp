import type { Metadata } from "next";
import { ScheduleRegisterScreen } from "@/features/compliance/components/ScheduleRegisterScreen";

export const metadata: Metadata = { title: "Schedule X records" };

export default function Page() {
  return <ScheduleRegisterScreen title="Schedule X records" description="Supplies, receipts and retained duplicate prescriptions of Schedule X drugs." fixedSchedule="X" />;
}
