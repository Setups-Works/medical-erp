"use client";

import { useMemo } from "react";
import { useTasks } from "./client";
import { useLookups } from "./maps";
import { PHASES, buildReport, currentPhase, type PhaseReport } from "./phase-gate";
import { useProductMap } from "./product";
import type { TaskT } from "./types";

/**
 * One source for the three tracks (pages, features, board cards) of every phase. Build plan, Ship Marunthagam and
 * Pages + prompts all use the same reports, so their numbers cannot disagree.
 * One query per phase keeps each under the API's 500-card cap; hooks stay in a fixed order.
 */
export function useReports(): { reports: Record<string, PhaseReport> | null; now: string | null } {
  const { data: map } = useProductMap();
  const { userMap } = useLookups();
  const t0 = useTasks("phase=P0&limit=500");
  const t1 = useTasks("phase=P1&limit=500");
  const t2 = useTasks("phase=P2&limit=500");
  const t3 = useTasks("phase=P3&limit=500");
  const t4 = useTasks("phase=P4&limit=500");
  const t5 = useTasks("phase=P5&limit=500");
  const t6 = useTasks("phase=P6&limit=500");
  const t7 = useTasks("phase=P7&limit=500");
  const t8 = useTasks("phase=P8&limit=500");
  const loaded = [t0, t1, t2, t3, t4, t5, t6, t7, t8].every((t) => t.data);
  const byPhase = useMemo<Record<string, TaskT[]>>(
    () => ({ P0: t0.data ?? [], P1: t1.data ?? [], P2: t2.data ?? [], P3: t3.data ?? [], P4: t4.data ?? [], P5: t5.data ?? [], P6: t6.data ?? [], P7: t7.data ?? [], P8: t8.data ?? [] }),
    [t0.data, t1.data, t2.data, t3.data, t4.data, t5.data, t6.data, t7.data, t8.data],
  );
  const names = useMemo(() => new Map([...userMap.entries()].map(([id, u]) => [id, u.name] as [string, string])), [userMap]);
  const reports = useMemo(() => (map && loaded ? Object.fromEntries(PHASES.map((p) => [p, buildReport(map, byPhase[p], p, names)])) : null), [map, loaded, byPhase, names]);
  const now = useMemo(() => (map && loaded ? currentPhase(map, byPhase) : null), [map, loaded, byPhase]);
  return { reports, now };
}
