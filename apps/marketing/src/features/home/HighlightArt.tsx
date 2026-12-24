import { Icon } from "@/components/ui/Icon";
import type { HighlightId } from "@/content/standouts";
import { cn } from "@/lib/cn";
import { QR_PATH, QR_SIZE } from "@/features/standouts/sampleQr";

/* Small pictures for the highlight cards, about 300 px wide. Decorative: the card's text says the same. Figures match the demos. */

const row = "flex items-center justify-between gap-2 rounded-row px-3 py-3 whitespace-nowrap max-sm:text-[14px] sm:px-4";

function Connect() {
  return (
    <span className="block">
      <span className="flex items-center">
        <span className="grid h-24 flex-1 place-items-center rounded-card bg-green-wash font-medium">Your shop</span>
        <span className="h-0.5 w-7 bg-green" />
        <span className="grid h-24 flex-1 place-items-center rounded-card bg-green font-medium text-paper">Distributor</span>
      </span>
      <span className="num mx-auto mt-4 block w-fit rounded-full bg-ink px-5 py-2.5 font-mono text-[16px] tracking-[0.08em] text-paper">K7QM 2XRA 9TBD</span>
    </span>
  );
}

function Compare() {
  return (
    <span className="grid gap-2">
      {[["Vaigai Drug House", "₹61.67"], ["Kaveri Pharma", "₹65.45"], ["Porunai Agencies", "₹68.00"]].map(([a, b], i) => (
        <span key={a} className={cn(row, i === 0 ? "bg-green text-paper" : "bg-soft")}><span className="font-medium">{a}</span><span className="num text-[17px] font-semibold sm:text-[19px]">{b}</span></span>
      ))}
    </span>
  );
}

function Swap() {
  return (
    <span className="block">
      <span className={cn(row, "bg-soft")}><s className="text-ink-3">Telmivora 40</s><span className="num text-ink-3">₹142.00</span></span>
      <span className={cn(row, "mt-2 bg-green-wash")}><span className="font-medium">Tensaril 40</span><span className="num font-semibold">₹72.00</span></span>
      <span className="mt-4 flex items-baseline gap-3 px-1"><span className="num text-[42px] leading-none font-semibold tracking-[-0.04em] text-green">₹70.00</span><span className="text-[15px] text-ink-3">less</span></span>
    </span>
  );
}

function Move() {
  return (
    <span className="grid gap-5">
      {[["Main Road", "5 strips", "w-[12%]"], ["Temple Street", "45 strips", "w-[88%]"]].map(([a, b, w], i) => (
        <span key={a} className="block">
          <span className="flex justify-between text-[15px]"><span className="font-medium">{a}</span><span className="num text-ink-2">{b}</span></span>
          <span className="mt-2 block h-9 overflow-hidden rounded-full bg-soft-2"><span className={cn("block h-full rounded-full", w, i ? "bg-green" : "bg-amber-pack")} /></span>
        </span>
      ))}
    </span>
  );
}

function Signals() {
  return (
    <span className="relative flex h-44 items-end justify-between gap-3">
      <span className="absolute inset-x-0 bottom-[62%] border-t-2 border-dashed border-ink-3" />
      {["h-[25%]", "h-[88%]", "h-[14%]", "h-[38%]", "h-[30%]"].map((h, i) => <span key={h} className={cn("flex-1 rounded-t-[10px]", h, i === 1 ? "bg-amber-pack" : "bg-mint")} />)}
    </span>
  );
}

function Outage() {
  return (
    <span className="block">
      <span className="flex w-fit items-center gap-2.5 rounded-full bg-amber-wash px-4 py-2 font-medium text-amber"><Icon name="wifiOff" className="size-5" />No internet</span>
      <span className="mt-4 grid gap-2">
        {["₹127.08", "₹109.20"].map((x) => <span key={x} className={cn(row, "bg-soft")}><span className="flex items-center gap-2.5"><Icon name="check" className="size-5 text-green" />Bill saved</span><span className="num font-semibold">{x}</span></span>)}
      </span>
    </span>
  );
}

function Verify() {
  return (
    <span className="relative mx-auto block w-[190px] rounded-card bg-soft p-5">
      <svg viewBox={`0 0 ${QR_SIZE} ${QR_SIZE}`} shapeRendering="crispEdges" className="block w-full fill-ink"><path d={QR_PATH} /></svg>
      <span className="absolute -right-5 -bottom-4 grid size-16 place-items-center rounded-full bg-green text-paper shadow-[0_0_0_6px_var(--color-paper)]"><Icon name="check" className="size-8" /></span>
    </span>
  );
}

function Practise() {
  return (
    <span className="slip-edge mx-auto block w-[230px] rounded-t-row bg-soft px-5 pt-5 pb-8">
      <span className="block text-center font-medium">Practice company</span>
      <span className="mt-3 flex justify-between border-t border-line pt-2.5 text-[15px]"><span>Telmivora 40</span><span className="num">₹142.00</span></span>
      <span className="mt-1.5 flex justify-between text-[15px]"><span>Zerinova 10</span><span className="num">₹58.00</span></span>
      <span className="mt-4 block -rotate-3 rounded-[10px] border-2 border-red py-1.5 text-center text-[14px] font-semibold text-red">Not a tax invoice</span>
    </span>
  );
}

const pictures: Record<HighlightId, () => React.ReactNode> = { connect: Connect, compare: Compare, swap: Swap, move: Move, signals: Signals, outage: Outage, verify: Verify, practise: Practise };

export function HighlightArt({ id }: { id: HighlightId }) {
  const Picture = pictures[id];
  return <span aria-hidden className="block w-full max-w-[320px] text-[15px] leading-normal"><Picture /></span>;
}
