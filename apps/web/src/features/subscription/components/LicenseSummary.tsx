import type { LicenseState } from "@marunthagam/api-client";
import { Badge, formatDateLong } from "@marunthagam/ui";
import { editionLabel, limitLines } from "../utils";

/** The plan a license gives: name, edition, dates, the key's last four characters and the limits in words. */
export function LicenseSummary({ license }: { license: LicenseState }) {
  const lines = limitLines(license.limits);
  return (
    <div className="flex flex-col gap-4" data-testid="license-summary">
      <dl className="grid gap-x-8 gap-y-3 sm:grid-cols-2">
        <Row label="Plan" value={license.plan?.name ?? ""} />
        <Row label="Edition" value={editionLabel(license.plan?.edition)} />
        <Row label="Valid from" value={license.validFrom ? formatDateLong(license.validFrom) : ""} />
        <Row label="Valid until" value={license.validUntil ? formatDateLong(license.validUntil) : ""} testId="license-valid-until" />
        {license.keyLast4 && <Row label="License key" value={`ending ${license.keyLast4}`} mono />}
        {license.activatedAt && <Row label="Activated" value={formatDateLong(license.activatedAt)} />}
      </dl>
      {license.trial && <Badge tint="amber">Trial</Badge>}
      <div>
        <h3 className="mb-2 text-[13px] font-medium text-ink">What your plan allows</h3>
        <dl className="grid gap-x-8 gap-y-2 sm:grid-cols-2">
          {lines.map((l) => (
            <Row key={l.label} label={l.label} value={l.text} />
          ))}
        </dl>
        <p className="mt-2 text-[12.5px] text-ink-3">People and branches are checked now. Devices and bills a month aren&rsquo;t checked yet.</p>
      </div>
    </div>
  );
}

function Row({ label, value, mono, testId }: { label: string; value: string; mono?: boolean; testId?: string }) {
  return (
    <div className="flex flex-col gap-0.5">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className={mono ? "font-mono text-[13.5px] text-ink" : "text-[13.5px] text-ink"} data-testid={testId}>
        {value}
      </dd>
    </div>
  );
}
