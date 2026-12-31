"use client";

import { EmptyState, formatDate } from "@marunthagam/ui";
import { useOwnLicences } from "@/features/licenceRegister/queries";
import { DashCard } from "../DashCard";
import { MeterRow } from "../MeterRow";
import { StatusText, type StatusTone } from "../StatusText";
import { CardState } from "./CardState";

const TONE: Record<string, StatusTone> = { EXPIRED: "crit", EXPIRING: "warn" };

/** The business's own licences and how long each is valid, soonest first (CMP-05, GET /api/v1/licence-register/own). */
export function ComplianceCard({ className }: { className?: string }) {
  const licences = useOwnLicences("");
  const rows = [...(licences.data?.items ?? [])].sort((a, b) => (a.daysLeft ?? Infinity) - (b.daysLeft ?? Infinity)).slice(0, 4);
  return (
    <DashCard title="Compliance" note="licences" href="/compliance/licences/" linkLabel="View all" className={className} data-testid="home-compliance">
      {!licences.data ? (
        <CardState query={licences} />
      ) : rows.length === 0 ? (
        <EmptyState title="No licences recorded yet." />
      ) : (
        <ul>
          {rows.map((r) => (
            <MeterRow
              key={r.id}
              label={`${r.kindLabel} ${r.number}`}
              note={[r.branchName ?? r.companyName, r.validTo ? `valid until ${formatDate(r.validTo)}` : "no end date"].filter(Boolean).join(" · ")}
              value={<StatusText tone={TONE[r.status ?? ""] ?? "ok"}>{r.status === "EXPIRED" ? "Expired" : r.daysLeft == null ? "Valid" : `${r.daysLeft} days`}</StatusText>}
            />
          ))}
        </ul>
      )}
    </DashCard>
  );
}
