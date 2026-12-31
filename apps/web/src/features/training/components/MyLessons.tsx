"use client";

import { useState } from "react";
import type { MyTraining } from "@marunthagam/api-client";
import { Badge, Button, Card, Progress } from "@marunthagam/ui";
import { LESSON_STATUS } from "../utils";
import { CertificateCard } from "./CertificateCard";
import { LessonSheet } from "./LessonSheet";

export function MyLessons({ training }: { training: MyTraining }) {
  const [code, setCode] = useState<string | null>(null);
  const lessons = training.lessons ?? [];
  const passed = training.passed ?? 0;
  return (
    <div className="flex flex-col gap-4">
      <div className="flex max-w-md flex-col gap-1.5" data-testid="training-progress">
        <p className="text-[13px] text-ink-2">{`${passed} of ${lessons.length} lessons passed`}</p>
        <Progress value={passed} max={lessons.length} label="Lessons passed" />
      </div>
      <CertificateCard training={training} />
      <ul className="grid gap-3 md:grid-cols-2" aria-label="My lessons">
        {lessons.map((l) => {
          const status = LESSON_STATUS[l.status ?? ""];
          return (
            <li key={l.code}>
              <Card className="flex h-full flex-col gap-2 p-4" data-testid={`lesson-${l.code}`}>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <h2 className="text-[14px] font-medium text-ink">{l.title}</h2>
                  <Badge tint={status?.tint ?? "slate"}>{status?.label ?? l.status}</Badge>
                </div>
                <p className="text-[13px] text-ink-3">{l.summary}</p>
                <div className="mt-auto flex items-center justify-between gap-2 pt-1">
                  <span className="text-[12.5px] text-ink-3">{`About ${l.minutes} minutes`}</span>
                  <Button size="sm" variant="outline" aria-label={`${l.status === "PASSED" ? "Read again" : "Start the lesson"}: ${l.title}`} onClick={() => setCode(l.code ?? null)}>
                    {l.status === "PASSED" ? "Read again" : "Start the lesson"}
                  </Button>
                </div>
              </Card>
            </li>
          );
        })}
      </ul>
      <LessonSheet key={code ?? "none"} lesson={lessons.find((l) => l.code === code) ?? null} onClose={() => setCode(null)} />
    </div>
  );
}
