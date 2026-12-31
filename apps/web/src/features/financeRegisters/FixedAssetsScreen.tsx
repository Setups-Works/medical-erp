"use client";

import { useState } from "react";
import { Button, Callout, Card, formatDate, formatMoney } from "@marunthagam/ui";
import { fixedAssetForm } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { RegisterForm } from "./RegisterForm";
import { RegisterPage } from "./RegisterPage";
import { useAssets, useRefresh } from "./queries";

const CLASSES = [{ value: "FURNITURE", label: "Furniture and fixtures" }, { value: "COMPUTERS", label: "Computers and printers" }, { value: "COLD_STORAGE", label: "Refrigerator / cold storage" }];
const METHODS = [{ value: "SLM", label: "Straight line (SLM)" }, { value: "WDV", label: "Written down value (WDV)" }];
export const PAID = [{ value: "CASH", label: "Cash" }, { value: "BANK_DEFAULT", label: "Bank" }];

/** /finance/assets (ACX-04). */
export function FixedAssetsScreen() {
  return (
    <RegisterPage title="Fixed assets" description="Assets, their purchase and yearly depreciation at the rate you set.">
      {(canPost) => <Body canPost={canPost} />}
    </RegisterPage>
  );
}

function Body({ canPost }: { canPost: boolean }) {
  const assets = useAssets();
  const refresh = useRefresh();
  const [failure, setFailure] = useState("");
  const book = (id: string, year: number) => {
    setFailure("");
    refresh(api.post("/api/v1/accounting/assets/{id}/depreciation/{fyYear}", { params: { id, fyYear: year } })).catch((e) => setFailure(problemMessage(e, "Couldn’t book it.")));
  };
  return (
    <>
      {canPost && (
        <RegisterForm title="Add an asset" submit="Add asset" schema={fixedAssetForm}
          fields={[{ key: "name", label: "Asset name" }, { key: "assetClass", label: "Class", options: CLASSES }, { key: "purchaseDate", label: "Bought on", type: "date" }, { key: "cost", label: "Cost", type: "decimal" }, { key: "salvage", label: "Salvage value", type: "decimal" }, { key: "method", label: "Method", options: METHODS }, { key: "ratePct", label: "Rate % a year", type: "decimal" }, { key: "paidFrom", label: "Paid from", options: PAID }]}
          onSubmit={(v, id) => refresh(api.post("/api/v1/accounting/assets", { body: { id, name: v.name, assetClass: v.assetClass, purchaseDate: v.purchaseDate, cost: v.cost, salvage: v.salvage, method: v.method, ratePct: v.ratePct, paidFrom: v.paidFrom } as never }))} />
      )}
      {failure && <Callout tone="critical">{failure}</Callout>}
      {assets.data?.length === 0 && <Callout>No assets yet.</Callout>}
      {(assets.data ?? []).map((a) => {
        const next = (a.schedule ?? []).find((y) => !y.booked);
        return (
          <Card key={a.id} className="flex flex-col gap-2 p-4">
            <h2 className="text-[14px] font-medium text-ink">{a.name}</h2>
            <p className="text-[12.5px] text-ink-3">Bought {formatDate(a.purchaseDate ?? "")} for {formatMoney(a.cost)} · {a.method} {a.ratePct}% · book value {formatMoney(a.bookValue)}</p>
            <ul className="divide-y divide-line">
              {(a.schedule ?? []).slice(0, 10).map((y) => (
                <li key={y.fyYear} className="flex flex-wrap justify-between gap-2 py-1 text-[13px] text-ink">
                  <span>FY {y.fyYear}-{(y.fyYear ?? 0) + 1}</span>
                  <span className="tabular-nums">{formatMoney(y.depreciation)} → {formatMoney(y.closing)}{y.booked ? " · booked" : ""}</span>
                </li>
              ))}
            </ul>
            {canPost && next && (
              <div>
                <Button size="sm" variant="outline" onClick={() => book(a.id ?? "", next.fyYear ?? 0)}>Book FY {next.fyYear}-{(next.fyYear ?? 0) + 1}</Button>
              </div>
            )}
          </Card>
        );
      })}
    </>
  );
}
