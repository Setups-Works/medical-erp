"use client";

import { Card, DataTable, formatDate, formatMoney } from "@marunthagam/ui";
import { taxDeductionForm, taxSectionForm } from "@marunthagam/validation";
import { useLedgers } from "@/features/finance/booksQueries";
import { api } from "@/lib/api";
import { RegisterForm } from "./RegisterForm";
import { RegisterPage } from "./RegisterPage";
import { useRefresh, useTaxDeductions, useTaxSections } from "./queries";

const KINDS = [{ value: "TDS", label: "TDS (deducted on payments)" }, { value: "TCS", label: "TCS (collected on receipts)" }];

/** /finance/tds-sections (ACX-06). */
export function TdsSectionsScreen() {
  return (
    <RegisterPage title="TDS / TCS sections" description="Your sections, rates and thresholds, and the tax worked out from them.">
      {(canPost) => <Body canPost={canPost} />}
    </RegisterPage>
  );
}

function Body({ canPost }: { canPost: boolean }) {
  const sections = useTaxSections();
  const deductions = useTaxDeductions();
  const ledgers = useLedgers("", "", "");
  const refresh = useRefresh();
  return (
    <>
      {canPost && (
        <RegisterForm title="Add a section rate" submit="Add section" schema={taxSectionForm}
          fields={[{ key: "kind", label: "Type", options: KINDS }, { key: "code", label: "Section code" }, { key: "name", label: "Description" }, { key: "ratePct", label: "Rate %", type: "decimal" }, { key: "threshold", label: "Yearly threshold", type: "decimal" }, { key: "effectiveFrom", label: "Applies from", type: "date" }]}
          onSubmit={(v, id) => refresh(api.post("/api/v1/accounting/tax-sections", { body: { id, kind: v.kind, code: v.code, name: v.name, ratePct: v.ratePct, threshold: v.threshold, effectiveFrom: v.effectiveFrom } as never }))} />
      )}
      <Card className="p-0">
        <DataTable label="Sections" rows={sections.data ?? []} loading={sections.isPending} emptyTitle="No sections yet" getKey={(r) => r.id ?? ""}
          columns={[
            { key: "kind", header: "Type", cell: (r) => r.kind },
            { key: "code", header: "Section", cell: (r) => `${r.code} · ${r.name}` },
            { key: "rate", header: "Rate %", cell: (r) => r.ratePct, numeric: true },
            { key: "threshold", header: "Threshold", cell: (r) => formatMoney(r.threshold), numeric: true },
            { key: "from", header: "From", cell: (r) => formatDate(r.effectiveFrom ?? "") },
          ]} />
      </Card>
      {canPost && (
        <RegisterForm title="Work out a deduction" submit="Post deduction" schema={taxDeductionForm}
          fields={[
            { key: "sectionId", label: "Section rate", options: (sections.data ?? []).map((s) => ({ value: s.id ?? "", label: `${s.kind} ${s.code} @ ${s.ratePct}%` })) },
            { key: "ledgerId", label: "Party account", options: (ledgers.data?.items ?? []).map((l) => ({ value: l.id ?? "", label: l.name ?? "" })) },
            { key: "date", label: "Date", type: "date" },
            { key: "amount", label: "Payment or receipt amount", type: "decimal" },
          ]}
          onSubmit={(v, id) => refresh(api.post("/api/v1/accounting/tax-deductions", { body: { id, sectionId: v.sectionId, ledgerId: v.ledgerId, date: v.date, amount: v.amount } as never }))} />
      )}
      <Card className="p-0">
        <DataTable label="Deductions" rows={deductions.data ?? []} loading={deductions.isPending} emptyTitle="No deductions yet" getKey={(r) => r.id ?? ""}
          columns={[
            { key: "date", header: "Date", cell: (r) => formatDate(r.date ?? "") },
            { key: "section", header: "Section", cell: (r) => `${r.kind} ${r.code}` },
            { key: "party", header: "Account", cell: (r) => r.ledgerName },
            { key: "amount", header: "Amount", cell: (r) => formatMoney(r.amount), numeric: true },
            { key: "tax", header: "Tax", cell: (r) => formatMoney(r.tax), numeric: true },
          ]} />
      </Card>
    </>
  );
}
