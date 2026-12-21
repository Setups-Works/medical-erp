/** Fast-moving stock (ANX-02): the period of the ranking. Both ends are optional (the API fills in its default window); the API also limits the length. */
import { z } from "zod";

const day = /^\d{4}-\d{2}-\d{2}$/;

export function fastMovingPeriod(today: string) {
  return z
    .object({ from: z.string(), to: z.string() })
    .superRefine((v, ctx) => {
      if (v.from !== "" && !day.test(v.from)) ctx.addIssue({ code: "custom", path: ["from"], message: "Pick a date." });
      if (v.to !== "" && !day.test(v.to)) ctx.addIssue({ code: "custom", path: ["to"], message: "Pick a date." });
      if (v.to !== "" && v.to > today) ctx.addIssue({ code: "custom", path: ["to"], message: "Pick today or an earlier date." });
      if (v.from !== "" && v.from > (v.to || today)) ctx.addIssue({ code: "custom", path: ["from"], message: "Start must be on or before the end." });
    });
}
