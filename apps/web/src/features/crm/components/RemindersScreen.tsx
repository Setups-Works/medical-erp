"use client";

import { PageHeader } from "@meno/ui";
import { FollowUps } from "./FollowUps";

/** /crm/reminders: staff follow-ups (CRM-06). */
export function RemindersScreen() {
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="Reminders" description="Calls to make and payments to collect." />
      <FollowUps />
    </div>
  );
}
