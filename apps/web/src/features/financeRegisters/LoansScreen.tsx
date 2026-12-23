"use client";

import { useState } from "react";
import { Button, Callout, Card, formatDate, formatMoney } from "@meno/ui";
import { loanForm } from "@meno/validation";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { PAID } from "./FixedAssetsScreen";
import { RegisterForm } from "./RegisterForm";
import { RegisterPage } from "./RegisterPage";
import { useLoans, useRefresh } from "./queries";

const SECURED = [{ value: "yes", label: "Secured" }, { value: "no", label: "Unsecured" }];

/** /finance/loans (ACX-05). */
export function LoansScreen() {
  return (
    <RegisterPage title="Loans" description="Money borrowed, monthly instalments and the interest booked.">
      {(canPost) => <Body canPost={canPost} />}
    </RegisterPage>
  );
}

function Body({ canPost }: { canPost: boolean }) {
  const loans = useLoans();
  const refresh = useRefresh();
  const [failure, setFailure] = useState("");
  const pay = (id: string, number: number) => {
    setFailure("");
    refresh(api.post("/api/v1/accounting/loans/{id}/instalments/{number}", { params: { id, number: String(number) } })).catch((e) => setFailure(problemMessage(e, "Couldn’t book it.")));
  };
  return (
    <>
      {canPost && (
        <RegisterForm title="Add a loan" submit="Add loan" schema={loanForm}
          fields={[{ key: "lender", label: "Lender" }, { key: "loanDate", label: "Received on", type: "date" }, { key: "principal", label: "Amount", type: "decimal" }, { key: "annualRatePct", label: "Interest % a year", type: "decimal" }, { key: "months", label: "Months", type: "decimal" }, { key: "secured", label: "Security", options: SECURED }, { key: "account", label: "Received into", options: PAID }]}
          onSubmit={(v, id) => refresh(api.post("/api/v1/accounting/loans", { body: { id, lender: v.lender, loanDate: v.loanDate, principal: v.principal, annualRatePct: v.annualRatePct, months: Number(v.months), secured: v.secured === "yes", account: v.account } as never }))} />
      )}
      {failure && <Callout tone="critical">{failure}</Callout>}
      {loans.data?.length === 0 && <Callout>No loans yet.</Callout>}
      {(loans.data ?? []).map((l) => {
        const next = (l.schedule ?? []).find((i) => !i.paid);
        return (
          <Card key={l.id} className="flex flex-col gap-2 p-4">
            <h2 className="text-[14px] font-medium text-ink">{l.lender}</h2>
            <p className="text-[12.5px] text-ink-3">{formatMoney(l.principal)} on {formatDate(l.loanDate ?? "")} at {l.annualRatePct}% for {l.months} months · outstanding {formatMoney(l.outstanding)}</p>
            <ul className="max-h-64 divide-y divide-line overflow-y-auto">
              {(l.schedule ?? []).map((i) => (
                <li key={i.number} className="flex flex-wrap justify-between gap-2 py-1 text-[13px] text-ink">
                  <span>{i.number}. {formatDate(i.dueDate ?? "")}</span>
                  <span className="tabular-nums">{formatMoney(i.emi)} (interest {formatMoney(i.interest)}){i.paid ? " · paid" : ""}</span>
                </li>
              ))}
            </ul>
            {canPost && next && (
              <div>
                <Button size="sm" variant="outline" onClick={() => pay(l.id ?? "", next.number ?? 0)}>Pay instalment {next.number}</Button>
              </div>
            )}
          </Card>
        );
      })}
    </>
  );
}
