import { z } from "zod";

// ---------------------------------------------------------------- choosing a plan on a trial (PLT-14): mirrors PlanSelectionService in marunthagam-api

/** The plan page: one plan is chosen. Edition, usage and sale-date rules are checked by the API (and shown as the plan's reason). */
export const choosePlanForm = z.object({ planId: z.string().min(1, "Choose a plan.") });
export type ChoosePlanForm = z.input<typeof choosePlanForm>;
