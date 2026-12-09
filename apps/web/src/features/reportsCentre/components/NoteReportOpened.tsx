"use client";

import { useNoteReportOpened } from "../queries";

/** Renders nothing; tells the Reports centre this report was opened (its "Recently opened" list). Put it in a report's page. */
export function NoteReportOpened({ code }: { code: string }) {
  useNoteReportOpened(code);
  return null;
}
