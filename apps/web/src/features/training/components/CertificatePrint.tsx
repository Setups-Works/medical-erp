/** @jsxImportSource react */
"use client";

import type { TrainingCertificate } from "@marunthagam/api-client";
import { formatDate } from "@marunthagam/ui";
import { PrintOnly } from "@/features/platform/components/PrintOnly";

/** In-house training only: the paper says so, so nobody takes it for a pharmacist's or a government qualification. */
export function CertificatePrint({ certificate: c, onDone }: { certificate: TrainingCertificate; onDone: () => void }) {
  return (
    <PrintOnly onDone={onDone}>
      <div className="flex flex-col gap-5 border p-10 text-[13px]">
        <p className="text-[14px]">{c.businessName}</p>
        <p className="text-[26px] font-semibold">Certificate of completion</p>
        <div>
          <p>This is to certify that</p>
          <p className="text-[22px] font-semibold">{c.personName}</p>
          <p>has completed these lessons and passed the quiz of each one:</p>
        </div>
        <ul className="list-disc pl-5">{(c.lessons ?? []).map((l) => <li key={l}>{l}</li>)}</ul>
        <p>{`${formatDate(c.issuedAt ?? "")} · No. ${c.number}`}</p>
        <p className="text-[11px]">In-house training on using Marunthagam. It is not a professional or government qualification.</p>
      </div>
    </PrintOnly>
  );
}
