"use client";

import { useEffect, useState } from "react";
import type { PosQuote } from "@marunthagam/api-client";
import { Button, Input, formatMoney } from "@marunthagam/ui";

const CODE = /^[A-Za-z0-9-]{3,20}$/;

type Props = {
  /** The code on the bill; empty when there is none. */
  code: string;
  quote: Pick<PosQuote, "offers" | "couponProblem"> | undefined;
  onApply: (code: string) => void;
  onDone: () => void;
};

/** Offers on this bill (PRC-15): what the server took off, and a coupon code typed or scanned. Enter puts the code on. */
export function PosOffers({ code, quote, onApply, onDone }: Props) {
  const [typed, setTyped] = useState(code);
  useEffect(() => setTyped(code), [code]);
  const wrong = typed !== "" && !CODE.test(typed);
  const apply = () => {
    if (wrong) return;
    onApply(typed.toUpperCase());
    onDone();
  };
  return (
    <div className="flex flex-col gap-1 text-[13px] text-ink-3" data-testid="pos-offers">
      <div className="flex items-center gap-2">
        <label htmlFor="pos-coupon">Coupon</label>
        <Input
          id="pos-coupon"
          autoComplete="off"
          maxLength={20}
          className="ml-auto h-8 w-32 px-2 font-mono uppercase"
          aria-invalid={wrong || Boolean(quote?.couponProblem)}
          value={typed}
          onChange={(e) => setTyped(e.target.value.trim())}
          onKeyDown={(e) => {
            if (e.key !== "Enter") return;
            e.preventDefault();
            apply();
          }}
          data-testid="pos-coupon"
        />
        <Button type="button" size="sm" variant="outline" disabled={wrong || typed.toUpperCase() === code} onClick={apply}>
          {typed === "" && code ? "Remove" : "Apply"}
        </Button>
      </div>
      {wrong && <p role="alert" className="text-[12px] text-critical">A code has 3 to 20 letters, digits or hyphens.</p>}
      {code && quote?.couponProblem && <p role="alert" className="text-[12px] text-critical" data-testid="pos-coupon-problem">{quote.couponProblem}</p>}
      {(quote?.offers ?? []).map((o) => (
        <p key={o.offerId} className="flex justify-between gap-3 text-[12.5px]">
          <span className="min-w-0 truncate text-ink-2">{o.name}{o.couponCode ? ` (${o.couponCode})` : ""}</span>
          <span className="tabular-nums text-ink-2">−{formatMoney(o.discount)}</span>
        </p>
      ))}
    </div>
  );
}
