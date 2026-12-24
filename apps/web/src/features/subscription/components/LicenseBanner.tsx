"use client";

import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Callout } from "@marunthagam/ui";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useLicenseStatus = () => useQuery({ queryKey: keys.licenseStatus, queryFn: () => api.get("/api/v1/license/status"), staleTime: 60 * 60_000, retry: false });

/** LIC-06: warns before the license ends, during the grace days and after. */
export function LicenseBanner() {
  const { data } = useLicenseStatus();
  if (!data || !["EXPIRING", "GRACE", "EXPIRED"].includes(data.state ?? "")) return null;
  const message =
    data.state === "EXPIRING"
      ? `Your license ends in ${data.daysLeft} days.`
      : data.state === "GRACE"
        ? "Your license has ended. You are in the grace days."
        : data.restricted
          ? "Your license has ended. New records can't be added; viewing and export still work."
          : "Your license has ended.";
  return (
    <div className="mb-3 print:hidden" data-testid="license-banner">
      <Callout tone={data.state === "EXPIRED" ? "critical" : "warning"}>
        {message}{" "}
        <Link href="/admin/license/" className="underline">
          License
        </Link>
      </Callout>
    </div>
  );
}
