"use client";

import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Badge, Callout, Card, PageHeader, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { indiaToday } from "@/features/platform/utils";
import { useLicense, usePlanCatalogue } from "../queries";
import { editionLabel, historyStatusLabel, meterInfo, meterPercent } from "../utils";
import { LicenseActivation } from "./LicenseActivation";
import { LicenseCertificate } from "./LicenseCertificate";
import { useLicenseStatus } from "./LicenseBanner";
import { RenewForm } from "./RenewForm";

/** Whole days from today (India) until the date; negative once it has passed. */
const daysLeft = (until: string) => {
  const today = indiaToday();
  return Math.round((Date.parse(until) - Date.parse(today)) / 86_400_000);
};

/** /admin/license (LIC-09): the plan, its dates, what is used of each limit, the masked key and past licenses. */
export function LicenseScreen() {
  const permissions = usePermissions();
  const mayView = permissions.has("subscription.license.view");
  const license = useLicense(mayView);
  const catalogue = usePlanCatalogue(permissions.has("subscription.plan.view"));
  const history = useQuery({ queryKey: keys.licenseHistory, queryFn: () => api.get("/api/v1/license/history"), enabled: mayView });
  if (!permissions.isPending && !mayView) return <Callout tone="critical">You don&rsquo;t have permission to see the license.</Callout>;
  const status = useLicenseStatus();
  const data = license.data;
  const left = data?.validUntil ? daysLeft(data.validUntil) : null;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="License" description="Your plan, how long it runs and what you have used." />
      {license.isError && <Callout tone="critical">{problemMessage(license.error, "Couldn't load the license.")}</Callout>}
      {license.isPending && <Skeleton className="h-32" />}
      {data && (
        <Card className="flex flex-col gap-1 p-4" data-testid="license-summary">
          <h2 className="text-[14px] font-medium text-ink">
            {data.plan?.name ?? "No plan"} {data.plan?.edition ? `· ${editionLabel(data.plan.edition)}` : ""} {data.trial && <Badge>Trial</Badge>}
          </h2>
          {data.validFrom && data.validUntil && (
            <p className="text-[13px] text-ink-2">
              {formatDate(data.validFrom)} to {formatDate(data.validUntil)}
              {left !== null && (left >= 0 ? ` · ${left} days left` : ` · expired ${-left} days ago`)}
            </p>
          )}
          {data.keyLast4 && <p className="text-[12.5px] text-ink-3">Key ending {data.keyLast4}</p>}
          <LicenseCertificate certificate={data.certificate} />
          <p className="text-[12.5px] text-ink-3">
            To renew or upgrade, contact Marunthagam from <Link href="/help/" className="underline">Help and support</Link>.
          </p>
        </Card>
      )}
      {data && !data.activated && <LicenseActivation onContinue={() => license.refetch()} />}
      {data?.activated && status.data?.renewalAllowed && permissions.has("subscription.license.activate") && <RenewForm />}
      {(catalogue.data?.meters ?? []).length > 0 && (
        <Card className="flex flex-col gap-3 p-4" data-testid="license-usage">
          <h2 className="text-[14px] font-medium text-ink">Limits and usage</h2>
          {(catalogue.data?.meters ?? []).map((m) => (
            <div key={m.key}>
              <div className="flex flex-wrap justify-between gap-2 text-[13px]">
                <span className="text-ink">{meterInfo(m.key).label}</span>
                <span className="text-ink-2">{m.used} of {m.limit == null ? "no limit" : m.limit}</span>
              </div>
              <div className="mt-1 h-1.5 overflow-hidden rounded-full bg-hover">
                <div className="h-full bg-ink-3" style={{ width: `${meterPercent(m.used, m.limit)}%` }} />
              </div>
            </div>
          ))}
        </Card>
      )}
      <Card className="flex flex-col gap-2 p-4" data-testid="license-history">
        <h2 className="text-[14px] font-medium text-ink">License history</h2>
        {history.isError && <Callout tone="critical">{problemMessage(history.error, "Couldn't load the history.")}</Callout>}
        {history.data && (history.data.items ?? []).length === 0 && <p className="text-[12.5px] text-ink-3">No license key has been activated yet.</p>}
        <ul className="flex flex-col divide-y divide-line">
          {(history.data?.items ?? []).map((h) => (
            <li key={`${h.keyLast4}-${h.startsOn}`} className="flex flex-wrap items-center gap-2 py-2 text-[12.5px]">
              <span className="min-w-0 flex-1 text-ink">{h.planName} · key ending {h.keyLast4}</span>
              <span className="text-ink-3">{h.startsOn && formatDate(h.startsOn)} to {h.expiresOn && formatDate(h.expiresOn)}</span>
              {h.proRataCredit != null && <span className="text-ink-3">Credit for unused days: {formatMoney(String(h.proRataCredit))}</span>}
              <Badge>{historyStatusLabel(h.status)}</Badge>
            </li>
          ))}
        </ul>
      </Card>
    </div>
  );
}
