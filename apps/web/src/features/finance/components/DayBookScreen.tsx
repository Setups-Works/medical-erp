"use client";

import { PageHeader } from "@marunthagam/ui";
import { BooksGate } from "./BooksGate";
import { DayBookView } from "./DayBookView";

/** /finance/day-book (ACC-06): every voucher of a period, as a page of its own over the books API. */
export function DayBookScreen() {
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Finance" title="Day book" description="Every voucher posted in a period, oldest first." className="mb-0" />
      <BooksGate>
        <DayBookView />
      </BooksGate>
    </div>
  );
}
