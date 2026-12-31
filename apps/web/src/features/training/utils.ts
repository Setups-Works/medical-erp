import type { Tint } from "@marunthagam/ui";

export const LESSON_STATUS: Record<string, { label: string; tint: Tint }> = {
  NOT_STARTED: { label: "Not started", tint: "slate" },
  NOT_PASSED: { label: "Not passed yet", tint: "amber" },
  PASSED: { label: "Passed", tint: "green" },
  CHANGED: { label: "Changed, take it again", tint: "amber" },
};

/** The chosen options in question order; a question left open stays undefined and the form check catches it. */
export const answerList = (count: number, chosen: Record<number, string>) => Array.from({ length: count }, (_, i) => (chosen[i + 1] ? Number(chosen[i + 1]) : undefined));
