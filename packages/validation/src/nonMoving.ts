/** Non-moving stock (INV-13): the two thresholds the report can be re-run with; the API takes the same ranges. Empty means the configured default. */
import { z } from "zod";

export const DEAD_DAYS_MIN = 30;
export const DEAD_DAYS_MAX = 1095;
export const COVER_DAYS_MIN = 30;
export const COVER_DAYS_MAX = 3650;

const days = (min: number, max: number) =>
  z.string().trim().refine((v) => v === "" || (/^[0-9]{1,4}$/.test(v) && Number(v) >= min && Number(v) <= max), `Enter ${min} to ${max} days, or leave it empty.`);

export const nonMovingThresholds = z.object({ deadDays: days(DEAD_DAYS_MIN, DEAD_DAYS_MAX), coverDays: days(COVER_DAYS_MIN, COVER_DAYS_MAX) });
