import type { Metadata } from "next";
import { ScheduleRegisterScreen } from "@/features/compliance/components/ScheduleRegisterScreen";

export const metadata: Metadata = { title: "Schedule H / H1 register" };
export default function Page() {
  return <ScheduleRegisterScreen />;
}
