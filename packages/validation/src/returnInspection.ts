import { z } from "zod";

// ---------------------------------------------------------------- return inspection (RET-08, /returns/inspection)

/** The API's own words (RETURNS_INSPECTION_*), so the screen and the server say the same thing. */
export const RETURN_INSPECTION_RESULT_MESSAGE = "Choose Saleable, Damaged or Expired.";
export const RETURN_INSPECTION_SEARCH_MESSAGE = "Type at least 2 letters to search.";
/** The longest note; the API sends the same number in GET /return-inspections/options (noteMaxLength) and the database enforces it. */
export const RETURN_INSPECTION_NOTE_MAX = 200;
export const RETURN_INSPECTION_NOTE_MESSAGE = `The note can be up to ${RETURN_INSPECTION_NOTE_MAX} characters.`;

/**
 * One saved decision: a result and an optional note. The result is plain text on purpose: the three results come from
 * GET /return-inspections/options, so they are not repeated here (the API refuses an unknown one).
 */
export const returnInspectionSave = z.object({
  result: z.string().trim().min(1, RETURN_INSPECTION_RESULT_MESSAGE),
  note: z.string().trim().max(RETURN_INSPECTION_NOTE_MAX, RETURN_INSPECTION_NOTE_MESSAGE),
});
export type ReturnInspectionSaveValues = z.input<typeof returnInspectionSave>;

/** The worklist search: blank, or 2+ characters after trimming. */
export const returnInspectionFilter = z.object({
  q: z.string().trim().refine((v) => v === "" || v.length >= 2, RETURN_INSPECTION_SEARCH_MESSAGE),
});
export type ReturnInspectionFilterValues = z.input<typeof returnInspectionFilter>;
