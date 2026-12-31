import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import { OutstandingReportsScreen } from "@/features/party/components/OutstandingReportsScreen";

export const metadata: Metadata = { title: "Outstanding report" };

export default function Page() {
  return (
    <div className="flex flex-col gap-3">
      <Link href="/reports/outstanding/by-area/" className="self-start text-[13px] text-ink underline underline-offset-4">By area, route or salesman</Link>
      <Suspense>
        <OutstandingReportsScreen basePath="/reports/outstanding" />
      </Suspense>
    </div>
  );
}
