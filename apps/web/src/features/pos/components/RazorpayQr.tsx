"use client";

import { useEffect, useRef, useState } from "react";
import { isApiError, type CounterPayment } from "@marunthagam/api-client";
import { Button, Callout, formatMoney } from "@marunthagam/ui";
import { toast } from "sonner";
import { InvoiceQr } from "@/features/sales/components/InvoiceQr";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { paise, rupees } from "../payment";
import { cancelCounterPayment, useAskCounterPayment, useCounterGateway, useCounterPayment } from "../queries";

/** Stops a QR nobody is waiting for. Money that arrived first is said, never dropped silently. */
async function stop(p: CounterPayment) {
  try {
    const end = await cancelCounterPayment(p.id ?? "");
    if (end.status === "PAID") toast.warning(`${formatMoney(end.amount)} was paid online (${end.paymentId}) as the QR was closed. Check it is on the bill, or refund it in Razorpay.`, { duration: Infinity });
  } catch {
    toast.warning(`Couldn't close the online payment QR for ${formatMoney(p.amount)}. Check Razorpay before taking the money again.`, { duration: Infinity });
  }
}

/**
 * POS-08: a QR for this bill through the business's own Razorpay account, watched until it is paid. Made only when asked
 * for, and closed when the amount changes or the cashier leaves UPI. `fallback` is the plain UPI ID QR, shown until then.
 */
export function RazorpayQr({ branchId, total, paid, reference, onPaid, fallback }: {
  branchId: string | undefined;
  /** undefined until the server has priced the bill. */
  total: string | undefined;
  paid: string | undefined;
  reference: string;
  onPaid: (amount: string, paymentId: string) => void;
  fallback: React.ReactNode;
}) {
  const gateway = useCounterGateway(true);
  const [asked, setAsked] = useState<CounterPayment | null>(null);
  const key = useIdempotencyKey();
  const ask = useAskCounterPayment();
  const seen = useCounterPayment(asked).data ?? asked;
  const status = seen?.status;
  const open = useRef<CounterPayment | null>(null);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      if (open.current) void stop(open.current);
      open.current = null;
    };
  }, []);

  useEffect(() => {
    if (!open.current || !status || status === "WAITING") return;
    open.current = null;
    if (status === "PAID" && seen?.amount && seen.paymentId) onPaid(rupees(paise(seen.amount)), seen.paymentId);
  }, [status, seen, onPaid]);

  // Only a new price closes the QR: while the bill is being priced again the total is briefly unknown.
  const changed = asked !== null && total !== undefined && paise(total) !== paise(asked.amount ?? "0");
  useEffect(() => {
    if (!changed || !open.current) return;
    void stop(open.current);
    open.current = null;
    setAsked(null);
  }, [changed]);

  if (paid) return <Callout tone="success"><span role="status" data-testid="pos-online-paid">{formatMoney(paid)} received through Razorpay ({reference}). Save the bill.</span></Callout>;
  if (!gateway.data?.ready) {
    if (fallback || !gateway.data) return fallback;
    return <p className="text-[12px] text-ink-3" data-testid="pos-upi-none">No QR to show. Add your UPI ID in Payment settings, or switch on Razorpay in Integrations.</p>;
  }

  const make = async () => {
    if (!branchId || !total || ask.isPending) return;
    try {
      const made = await ask.mutateAsync({ branchId, amount: rupees(paise(total)), key: key.get() });
      key.reset();
      if (!mounted.current) return void stop(made);
      open.current = made;
      setAsked(made);
    } catch (e) {
      // Without an answer the same key is used again, so a retry can't make a second QR.
      if (isApiError(e) && e.status !== 0 && e.code !== "PAYMENT_REQUEST_IN_PROGRESS") key.reset();
    }
  };

  return (
    <div className="flex flex-col gap-2" data-testid="pos-razorpay">
      {status === "WAITING" && seen?.url ? (
        <div className="flex items-center gap-3">
          <span data-testid="pos-razorpay-qr"><InvoiceQr value={seen.url} size={132} label={`Razorpay QR code for ${formatMoney(seen.amount)}`} /></span>
          <p className="min-w-0 text-[12px] text-ink-3" role="status">
            Waiting for <b className="font-medium text-ink">{formatMoney(seen.amount)}</b>. The customer scans this with the phone&rsquo;s camera and pays with any UPI app. This screen changes when it is paid.
          </p>
        </div>
      ) : (
        <>
          {fallback}
          {(status === "EXPIRED" || status === "CANCELLED") && <p className="text-[12px] text-ink-3">The last QR has ended without a payment.</p>}
          <Button type="button" variant="outline" size="sm" disabled={!branchId || total === undefined || paise(total) <= 0n} loading={ask.isPending} onClick={() => void make()} data-testid="pos-razorpay-ask">Show Razorpay QR</Button>
        </>
      )}
      {gateway.data.testMode && <p className="text-[12px] text-ink-3">Test mode: no real money moves. On the payment page, pay with the UPI ID <span className="font-mono text-ink-2">success@razorpay</span>.</p>}
      {ask.isError && <p role="alert" className="text-[12px] text-critical" data-testid="pos-razorpay-error">{problemMessage(ask.error, "Couldn't make the QR.")}</p>}
    </div>
  );
}
