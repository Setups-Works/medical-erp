"use client";

import { forwardRef, useEffect, useImperativeHandle, useRef, useState } from "react";
import { isApiError, type CounterPayment } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, formatMoney } from "@marunthagam/ui";
import { toast } from "sonner";
import { InvoiceQr } from "@/features/sales/components/InvoiceQr";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { problemMessage } from "@/lib/problem";
import { paise, rupees } from "../payment";
import { UpiQr } from "./UpiQr";
import { cancelCounterPayment, useAskCounterPayment, useCounterGateway, useCounterPayment } from "../queries";

/** Stops a QR nobody is waiting for. Money that arrived first is said, never dropped silently. */
async function stop(p: CounterPayment) {
  try {
    const end = await cancelCounterPayment(p.id ?? "");
    if (end.status === "PAID") toast.warning(`${formatMoney(end.amount)} was paid online (${end.paymentId}) as the QR was closed. Check it is on the bill, or send it back from Finance, Online payments.`, { duration: Infinity });
  } catch {
    toast.warning(`Couldn't close the online payment QR for ${formatMoney(p.amount)}. Check Razorpay before taking the money again.`, { duration: Infinity });
  }
}

/** Save on a UPI bill asks here first: true when the QR took over, false when the bill may simply be saved. */
export type RazorpayQrHandle = { ask: () => boolean };

/**
 * POS-08: a QR for this bill through the business's own Razorpay account, in a dialog and watched until it is paid. Save
 * opens it, so the cashier can't miss it; closing the dialog or a new amount closes the QR. `fallback` is the plain UPI ID QR.
 */
export const RazorpayQr = forwardRef<RazorpayQrHandle, {
  branchId: string | undefined;
  /** undefined until the server has priced the bill. */
  total: string | undefined;
  paid: string | undefined;
  reference: string;
  onPaid: (amount: string, paymentId: string) => void;
  /** The customer paid another way: save the bill as it is. */
  onSkip: () => void;
  fallback: React.ReactNode;
  /** One part of a split bill: the rest may still have to be entered, so the bill does not always save by itself. */
  part?: boolean;
}>(function RazorpayQr({ branchId, total, paid, reference, onPaid, onSkip, fallback, part }, ref) {
  const [shown, setShown] = useState(false);
  const gateway = useCounterGateway(true);
  const [asked, setAsked] = useState<CounterPayment | null>(null);
  const key = useIdempotencyKey();
  const ask = useAskCounterPayment();
  const seen = useCounterPayment(asked).data ?? asked;
  const status = seen?.status;
  const open = useRef<CounterPayment | null>(null);
  const mounted = useRef(true);
  const wanted = useRef(false);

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
    if (status === "PAID") setShown(false);
    if (status === "PAID" && seen?.amount && seen.paymentId) onPaid(rupees(paise(seen.amount)), seen.paymentId);
  }, [status, seen, onPaid]);

  // Only a new price closes the QR: while the bill is being priced again the total is briefly unknown.
  const changed = asked !== null && total !== undefined && paise(total) !== paise(asked.amount ?? "0");
  useEffect(() => {
    if (!changed || !open.current) return;
    void stop(open.current);
    open.current = null;
    setAsked(null);
    setShown(false);
  }, [changed]);

  const make = async () => {
    if (!branchId || !total || ask.isPending) return;
    try {
      const made = await ask.mutateAsync({ branchId, amount: rupees(paise(total)), key: key.get() });
      key.reset();
      if (!mounted.current || !wanted.current) return void stop(made);
      open.current = made;
      setAsked(made);
    } catch (e) {
      // Without an answer the same key is used again, so a retry can't make a second QR.
      if (isApiError(e) && e.status !== 0 && e.code !== "PAYMENT_REQUEST_IN_PROGRESS") key.reset();
    }
  };
  const show = () => {
    wanted.current = true;
    setAsked(null);
    ask.reset();
    setShown(true);
    void make();
  };
  const close = () => {
    wanted.current = false;
    if (open.current) void stop(open.current);
    open.current = null;
    setAsked(null);
    setShown(false);
  };
  useImperativeHandle(ref, () => ({
    ask: () => {
      if (shown) return true;
      // A typed reference means the money already came another way.
      if (!gateway.data?.ready || paid || reference.trim() || !branchId || total === undefined || paise(total) <= 0n) return false;
      show();
      return true;
    },
  }));

  if (paid) return <Callout tone="success"><span role="status" data-testid="pos-online-paid">{formatMoney(paid)} received through Razorpay ({reference}). {part ? "Enter how the rest is paid, then save the bill." : "Save the bill."}</span></Callout>;
  if (!gateway.data?.ready) {
    if (gateway.isError) return <>{fallback}<p className="text-[12px] text-ink-3" data-testid="pos-razorpay-unknown">Couldn&rsquo;t check whether Razorpay is on. Reload the page to try again.</p></>;
    if (fallback || !gateway.data) return fallback;
    return <p className="text-[12px] text-ink-3" data-testid="pos-upi-none">No QR to show. Add your UPI ID in Payment settings, or switch on Razorpay in Integrations.</p>;
  }

  const waiting = status === "WAITING" && seen?.url;
  return (
    <div className="flex flex-col gap-2" data-testid="pos-razorpay">
      <Button type="button" variant="outline" size="sm" disabled={!branchId || total === undefined || paise(total) <= 0n} onClick={show} data-testid="pos-razorpay-ask">Show Razorpay QR</Button>
      {fallback}
      <Dialog open={shown} onOpenChange={(o) => { if (!o) close(); }}>
        <DialogContent
          title={`Pay ${formatMoney(seen?.amount ?? total)} by UPI`}
          description={asked?.kind === "UPI_QR" ? "The customer scans this with GPay, PhonePe, Paytm or any UPI app." : "The customer scans this with the phone's camera and pays with any UPI app."}
          // The counter's F-keys belong to the bill behind; Escape still closes this.
          onKeyDown={(e) => { if (/^F\d+$/.test(e.key) || e.altKey) { e.preventDefault(); e.nativeEvent.stopPropagation(); } }}
          // Focus stays on the dialog itself: a stray Enter (or scan) must not press "Paid another way".
          onOpenAutoFocus={(e) => { e.preventDefault(); (e.currentTarget as HTMLElement).focus(); }}
          tabIndex={-1}
          footer={
            <>
              <Button variant="outline" onClick={() => { close(); onSkip(); }} data-testid="pos-razorpay-skip">{part ? "UPI paid another way" : "Paid another way, save bill"}</Button>
              {!waiting && <Button loading={ask.isPending} onClick={show} data-testid="pos-razorpay-again">New QR</Button>}
            </>
          }
        >
          <div className="flex flex-col items-center gap-3 text-center" data-testid="pos-razorpay-dialog">
            {waiting && <span data-testid="pos-razorpay-qr">{asked?.image
              ? <UpiQr picture={asked.image} amount={asked.amount ?? ""} label={`UPI QR code for ${formatMoney(seen.amount)}`} />
              : <InvoiceQr value={seen.url!} size={280} label={`${asked?.kind === "UPI_QR" ? "UPI" : "Razorpay"} QR code for ${formatMoney(seen.amount)}`} />}</span>}
            <p className="text-[13px] text-ink-2" role="status">
              {waiting ? part ? "Waiting for the UPI part of this bill." : "Waiting for the payment. The bill saves by itself when it arrives." : ask.isPending ? "Making the QR…" : status === "EXPIRED" || status === "CANCELLED" ? "This QR has ended without a payment." : ""}
            </p>
            {gateway.data.testMode && <p className="text-[12px] text-ink-3">Test mode: no real money moves, and UPI apps can&rsquo;t scan test QRs. Scan with the camera and pay with the UPI ID <span className="font-mono text-ink-2">success@razorpay</span>. Live keys show a QR for UPI apps.</p>}
            {waiting && !gateway.data.testMode && asked?.kind === "LINK" && <p className="text-[12px] text-ink-3">To let customers scan inside their UPI app, ask Razorpay support to switch on QR Codes for your account.</p>}
            {ask.isError && <p role="alert" className="text-[13px] text-critical" data-testid="pos-razorpay-error">{problemMessage(ask.error, "Couldn't make the QR.")}</p>}
          </div>
        </DialogContent>
      </Dialog>
    </div>
  );
});
