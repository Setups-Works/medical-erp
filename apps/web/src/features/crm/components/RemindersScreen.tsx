"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@meno/ui";
import { FollowUps } from "./FollowUps";
import { Refills } from "./Refills";

/** /crm/reminders?type=follow-up|refill: staff follow-ups (CRM-06) and refill reminders (PTY-09). */
export function RemindersScreen() {
  const router = useRouter();
  const type = useSearchParams().get("type") === "refill" ? "refill" : "follow-up";
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="Reminders" description="Calls to make, payments to collect and refills coming up." />
      <Tabs value={type} onValueChange={(v) => router.replace(`/crm/reminders/?type=${v}`)}>
        <TabsList>
          <TabsTrigger value="follow-up">Follow-ups</TabsTrigger>
          <TabsTrigger value="refill">Refills</TabsTrigger>
        </TabsList>
        <TabsContent value="follow-up">
          <FollowUps />
        </TabsContent>
        <TabsContent value="refill">
          <Refills />
        </TabsContent>
      </Tabs>
    </div>
  );
}
