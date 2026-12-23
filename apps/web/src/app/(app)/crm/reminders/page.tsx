import type { Metadata } from "next";
import { Suspense } from "react";
import { RemindersScreen } from "@/features/crm/components/RemindersScreen";

export const metadata: Metadata = { title: "Reminders" };

export default function Page() {
  return (
    <Suspense>
      <RemindersScreen />
    </Suspense>
  );
}
