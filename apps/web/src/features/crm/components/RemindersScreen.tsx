"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { DoseReminders } from "./DoseReminders";
import { FollowUps } from "./FollowUps";
import { Refills } from "./Refills";

/** /crm/reminders?type=follow-up|refill|dose: staff follow-ups (CRM-06), refill reminders (PTY-09) and dose reminders (NTF-06). */
export function RemindersScreen() {
  const router = useRouter();
  const asked = useSearchParams().get("type");
  const type = asked === "refill" || asked === "dose" ? asked : "follow-up";
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="Reminders" description="Calls to make, payments to collect and refills and dose reminders." />
      <Tabs value={type} onValueChange={(v) => router.replace(`/crm/reminders/?type=${v}`)}>
        <TabsList>
          <TabsTrigger value="follow-up">Follow-ups</TabsTrigger>
          <TabsTrigger value="refill">Refills</TabsTrigger>
          <TabsTrigger value="dose">Dose reminders</TabsTrigger>
        </TabsList>
        <TabsContent value="follow-up">
          <FollowUps />
        </TabsContent>
        <TabsContent value="refill">
          <Refills />
        </TabsContent>
        <TabsContent value="dose">
          <DoseReminders />
        </TabsContent>
      </Tabs>
    </div>
  );
}
