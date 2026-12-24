"use client";

import { Table, TBody, THead, Td, Th, Tr } from "@marunthagam/ui";
import { registerDate } from "../register";
import type { RegisterEntryRow } from "../queries";

/**
 * The register as a plain table: one row per prescription, the drugs listed in the row. Only the particulars Rule 65(3)
 * names (prescriber, patient, drug, quantity, with the manufacturer, batch and expiry of each supply) plus the date, Rx number, schedule filter, bill number and keep-until date.
 * It scrolls inside its own box on a phone; printing removes the box (globals.css).
 */
export function RegisterTable({ rows }: { rows: readonly RegisterEntryRow[] }) {
  return (
    <Table aria-label="Schedule register entries" data-testid="register-table" className="min-w-[1100px] print:min-w-0 print:text-[11px]">
      <THead>
        <tr>
          <Th>Date</Th>
          <Th>Rx no.</Th>
          <Th>Prescriber</Th>
          <Th>Patient</Th>
          <Th>Patient address</Th>
          <Th>Drug, quantity, maker, batch, expiry</Th>
          <Th>Sale no.</Th>
          <Th>Keep until</Th>
        </tr>
      </THead>
      <TBody>
        {rows.map((r) => (
          <Tr key={r.id} data-testid="register-row" className="align-top">
            <Td className="h-auto py-2 whitespace-nowrap">{registerDate(r.rxDate)}</Td>
            <Td className="h-auto py-2 font-mono text-[12.5px] break-words">{r.rxNumber || "—"}</Td>
            <Td className="h-auto min-w-[10rem] py-2">
              {r.prescriberName ? (
                <span className="flex flex-col">
                  <span className="break-words">{r.prescriberName}</span>
                  {r.prescriberAddress && <span className="text-[12.5px] break-words text-ink-3">{r.prescriberAddress}</span>}
                </span>
              ) : (
                "—"
              )}
            </Td>
            <Td className="h-auto py-2 break-words">{r.patientName || "—"}</Td>
            <Td className="h-auto min-w-[10rem] py-2 break-words">{r.patientAddress || "—"}</Td>
            <Td className="h-auto min-w-[12rem] py-2">
              {r.lines?.length ? (
                <ul className="flex flex-col gap-0.5">
                  {r.lines.map((l, i) => (
                    <li key={i} className="flex flex-col" data-testid="register-line">
                      <span className="flex flex-wrap justify-between gap-x-3">
                        <span className="break-words">{l.drugName}</span>
                        <span className="font-mono tabular-nums">{l.quantity}</span>
                      </span>
                      <span className="text-[12.5px] break-words text-ink-3">
                        {[l.manufacturer, l.batchNo && `Batch ${l.batchNo}`, l.expiryDate && `Exp ${registerDate(l.expiryDate)}`].filter(Boolean).join(" · ")}
                      </span>
                    </li>
                  ))}
                </ul>
              ) : (
                <span className="text-ink-3">No drugs recorded</span>
              )}
            </Td>
            <Td className="h-auto py-2 font-mono text-[12.5px] break-words">{r.saleNumber || "—"}</Td>
            <Td className="h-auto py-2 whitespace-nowrap">{registerDate(r.keepUntil)}</Td>
          </Tr>
        ))}
      </TBody>
    </Table>
  );
}
