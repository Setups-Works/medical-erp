"use client";

import { Callout, PageHeader, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useMyTraining } from "../queries";
import { MyLessons } from "./MyLessons";
import { StaffProgress } from "./StaffProgress";

/** /help/training (ADM-13): the lessons a person's permissions ask for, their quizzes and certificate, and the staff's progress. */
export function TrainingScreen() {
  const mine = useMyTraining();
  const d = mine.data;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Staff training" description="Short lessons for the work you do, a quiz after each one, and a certificate at the end." className="mb-2" />
      {mine.isError && <Callout tone="critical">{problemMessage(mine.error, "Couldn’t load your lessons.")}</Callout>}
      {mine.isPending && <Skeleton className="h-40" />}
      {d && !d.canSeeStaff && <MyLessons training={d} />}
      {d?.canSeeStaff && (
        <Tabs defaultValue="mine" className="flex flex-col gap-4">
          <TabsList aria-label="Staff training">
            <TabsTrigger value="mine">My lessons</TabsTrigger>
            <TabsTrigger value="staff">Staff progress</TabsTrigger>
          </TabsList>
          <TabsContent value="mine"><MyLessons training={d} /></TabsContent>
          <TabsContent value="staff"><StaffProgress /></TabsContent>
        </Tabs>
      )}
    </div>
  );
}
