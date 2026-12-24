"use client";

import type { ExitCertificate } from "@marunthagam/api-client";
import { Button, DataTable, formatCount, formatDate, type TableColumn } from "@marunthagam/ui";
import { useDownloadExitFile } from "../queries";

type Kept = NonNullable<ExitCertificate["kept"]>[number];

/** The deletion certificate: what was erased and what is kept by law, with the rule and the date each ends. */
export function CertificateView({ certificate, id }: { certificate: ExitCertificate; id: string }) {
  const pdf = useDownloadExitFile("certificate");
  const kept: TableColumn<Kept>[] = [
    { key: "label", header: "Kept", cell: (k) => k.label },
    { key: "records", header: "Records", numeric: true, cell: (k) => formatCount(k.records ?? 0) },
    { key: "until", header: "Kept until", cell: (k) => (k.keepUntil ? formatDate(k.keepUntil) : "") },
    { key: "basis", header: "Why", cell: (k) => k.legalBasis },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="dr-certificate">
      <h3 className="text-[13px] font-medium text-ink">Deletion certificate {certificate.number}</h3>
      <ul className="flex flex-col gap-1 text-[13px] text-ink-2" data-testid="dr-erased">
        {(certificate.erased ?? []).map((e) => <li key={e.code}>Erased: {e.label} ({formatCount(e.records ?? 0)} records)</li>)}
        <li>Sign-ins closed: {formatCount(certificate.usersClosed ?? 0)}</li>
      </ul>
      <DataTable label="Records kept by law" rows={certificate.kept ?? []} getKey={(k) => `${k.ruleCode}-${k.label}`} columns={kept} emptyTitle="Nothing is kept." data-testid="dr-kept" />
      <p className="text-[12.5px] text-ink-3">{certificate.statement}</p>
      <div><Button variant="outline" onClick={() => pdf.mutate(id)} loading={pdf.isPending} data-testid="dr-pdf">Download the certificate (PDF)</Button></div>
    </div>
  );
}
