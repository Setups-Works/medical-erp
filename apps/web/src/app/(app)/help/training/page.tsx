import type { Metadata } from "next";
import { TrainingScreen } from "@/features/training/components/TrainingScreen";

export const metadata: Metadata = { title: "Staff training" };

// PAGES.md /help/training (ADM-13): lessons and quizzes per permission, completion certificates.
export default function Page() {
  return <TrainingScreen />;
}
