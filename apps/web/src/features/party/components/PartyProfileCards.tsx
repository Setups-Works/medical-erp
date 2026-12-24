"use client";

import type { PartyProfileView } from "@marunthagam/api-client";
import { Badge, Card, formatDate } from "@marunthagam/ui";
import { usePartyOptions } from "../queries";
import { LicenceScanActions } from "./LicenceScanActions";

type Item = { code?: string; label?: string };
const labelOf = (items: readonly Item[] | undefined, code: string | undefined) => items?.find((i) => i.code === code)?.label ?? code ?? "";

/**
 * What the Add supplier / Add customer pages saved besides the identity: GST registration, credit limit, contacts,
 * addresses and licences (PTY-16 to PTY-19, PTY-24). Labels come from the options API. Shows nothing for a party
 * created before these fields existed (an import), and an expired licence is marked in words, never by colour alone.
 */
export function PartyProfileCards({ partyId, createPermission, profile }: { partyId: string; createPermission: string; profile: PartyProfileView | undefined }) {
  const options = usePartyOptions().data;
  if (!profile) return null;
  const contacts = profile.contacts ?? [];
  const addresses = profile.addresses ?? [];
  const licences = profile.licences ?? [];
  const today = new Date().toISOString().slice(0, 10);
  if (!profile.registrationType && contacts.length + addresses.length + licences.length === 0) return null;
  const states = new Map((options?.states ?? []).map((s) => [s.code, s.name]));

  return (
    <div className="flex flex-col gap-4" data-testid="party-profile-cards">
      <Card className="flex flex-col gap-3" data-testid="party-gst">
        <h2 className="text-[13.5px] font-medium text-ink">GST and credit</h2>
        <dl className="grid gap-x-6 gap-y-3 sm:grid-cols-2">
          <Row label="Type">{labelOf([...(options?.supplierTypes ?? []), ...(options?.customerTypes ?? [])], profile.kind)}</Row>
          <Row label="GST registration">{labelOf(options?.registrationTypes, profile.registrationType)}</Row>
          <Row label="Rates on their bills">{labelOf(options?.rateModes, profile.rateMode)}</Row>
          <Row label="Credit limit">{profile.creditLimit ? `₹${profile.creditLimit}` : ""}</Row>
          {profile.gstStatus && (
            <Row label="GST status (from the GST portal)">
              <span data-testid="party-gst-status">
                <Badge tint={profile.gstStatus === "ACTIVE" ? "green" : "amber"}>{profile.gstStatus === "ACTIVE" ? "Active" : profile.gstStatus === "SUSPENDED" ? "Suspended" : "Cancelled"}</Badge>
                {profile.gstLegalName && <span className="ml-2 text-ink-2">{profile.gstLegalName}</span>}
                {profile.gstCheckedAt && <span className="ml-2 text-[12.5px] text-ink-3">checked {profile.gstCheckedAt.slice(0, 10)}</span>}
              </span>
            </Row>
          )}
        </dl>
      </Card>

      <Card className="flex flex-col gap-3" data-testid="party-contacts">
        <h2 className="text-[13.5px] font-medium text-ink">Contacts</h2>
        {contacts.length === 0 ? <p className="text-[13px] text-ink-3">No contacts recorded.</p> : (
          <ul className="flex flex-col gap-3">
            {contacts.map((c) => (
              <li key={c.id} className="text-[13.5px] text-ink">
                <span className="font-medium">{c.person}</span> <Badge>{labelOf(options?.contactTypes, c.type)}</Badge>
                <div className="text-[12.5px] text-ink-3">{[c.designation, c.mobile && `+91 ${c.mobile}`, c.email, c.officeNo].filter(Boolean).join(" · ")}</div>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card className="flex flex-col gap-3" data-testid="party-addresses">
        <h2 className="text-[13.5px] font-medium text-ink">Addresses</h2>
        {addresses.length === 0 ? <p className="text-[13px] text-ink-3">No addresses recorded.</p> : (
          <ul className="flex flex-col gap-3">
            {addresses.map((a) => (
              <li key={a.id} className="text-[13.5px] text-ink">
                <Badge>{labelOf(options?.addressTypes, a.type)}</Badge> {a.name && <span className="font-medium">{a.name}</span>}
                <div className="text-[12.5px] text-ink-3">{[a.line1, a.line2, a.city, a.district, states.get(a.stateCode) ?? a.stateCode, a.pincode].filter(Boolean).join(", ")}</div>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <Card className="flex flex-col gap-3" data-testid="party-licences">
        <h2 className="text-[13.5px] font-medium text-ink">Licences</h2>
        {licences.length === 0 ? <p className="text-[13px] text-ink-3">No licences recorded.</p> : (
          <ul className="flex flex-col gap-3">
            {licences.map((l) => (
              <li key={l.id} className="text-[13.5px] text-ink">
                <span className="font-medium">{labelOf(options?.licenceKinds, l.kind)}{l.form ? ` · Form ${l.form}` : ""}</span> <span className="font-mono">{l.number}</span>
                <div className="text-[12.5px] text-ink-3">
                  {l.validFrom ? `Valid ${formatDate(l.validFrom)} to ` : "Valid to "}{l.validTo ? formatDate(l.validTo) : ""}
                  {(l.validTo ?? "") < today && <> · <span className="text-warning">Expired</span></>}
                </div>
                <LicenceScanActions partyId={partyId} licenceId={l.id ?? ""} number={l.number ?? ""} hasScan={Boolean(l.hasScan)} createPermission={createPermission} />
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-[12px] text-ink-3">{label}</dt>
      <dd className="mt-0.5 break-words text-[13.5px] text-ink">{children || <span className="text-ink-4">—</span>}</dd>
    </div>
  );
}
