import { cn } from "@/lib/cn";

/* The bill from the announcement poster, reused as the frame for every product illustration. */

export function Panel({ children, className, ...rest }: React.ComponentProps<"div">) {
  return (
    <div className={cn("rounded-panel bg-soft p-4 text-ink sm:p-6", className)} {...rest}>
      {children}
    </div>
  );
}

export function PanelHead({ left, right }: { left: React.ReactNode; right?: React.ReactNode }) {
  return (
    <div className="mb-3 flex items-baseline justify-between gap-4 px-1 text-[14px] text-ink-3">
      <span className="font-medium text-ink">{left}</span>
      {right && <span className="text-right">{right}</span>}
    </div>
  );
}

export function Row({ a, note, b, className }: { a: React.ReactNode; note?: React.ReactNode; b?: React.ReactNode; className?: string }) {
  return (
    <div className={cn("mt-2 flex items-center justify-between gap-4 rounded-row bg-paper px-4 py-3 text-[15px]", className)}>
      <span className="min-w-0">
        <span className="block font-medium">{a}</span>
        {note && <span className="block text-[13.5px] text-ink-3">{note}</span>}
      </span>
      {b != null && <span className="num shrink-0 text-right font-medium">{b}</span>}
    </div>
  );
}

export function TotalBar({ a, b, tone = "ink" }: { a: React.ReactNode; b: React.ReactNode; tone?: "ink" | "green" }) {
  return (
    <div className={cn("mt-3 flex items-center justify-between gap-4 rounded-row px-4 py-3.5 text-paper", tone === "ink" ? "bg-ink" : "bg-green")}>
      <span className="text-[15px]">{a}</span>
      <span className="num text-right text-[22px] font-semibold tracking-[-0.02em]">{b}</span>
    </div>
  );
}

const tones = { green: "bg-green-wash text-green", amber: "bg-amber-wash text-amber", red: "bg-red-wash text-red", plain: "bg-soft-2 text-ink-2" };

export function Tag({ tone = "plain", children }: { tone?: keyof typeof tones; children: React.ReactNode }) {
  return <span className={cn("inline-block rounded-full px-2.5 py-0.5 text-[13px] font-medium whitespace-nowrap", tones[tone])}>{children}</span>;
}
