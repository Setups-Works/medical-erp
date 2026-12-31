"use client";

import { motion } from "motion/react";
import { Icon } from "@/components/ui/Icon";
import { cn } from "@/lib/cn";
import { menu } from "../dashboard/data";

/*
 * One drawing per module on a 600 by 480 stage (.fit-stage scales it). Decorative: the open text says the same. Figures are
 * the module's sample figures (content/modules.ts). Parts arrive one after another; the parent plays "show".
 */
const ease = [0.16, 1, 0.3, 1] as const;
const part = {
  hide: { opacity: 0, y: 34, scale: 0.94 },
  show: { opacity: 1, y: 0, scale: 1, transition: { duration: 0.7, ease } },
};
const line = { hide: { pathLength: 0, opacity: 0 }, show: { pathLength: 1, opacity: 1, transition: { duration: 0.9, ease } } };

const P = ({ className, children }: { className?: string; children?: React.ReactNode }) => <motion.div variants={part} className={cn("absolute", className)}>{children}</motion.div>;
const card = "rounded-card bg-paper shadow-float";
const Pair = ({ a, b, className }: { a: string; b: string; className?: string }) => <div className={cn("flex items-baseline justify-between gap-4", className)}><span>{a}</span><span className="num font-semibold">{b}</span></div>;

const art: Record<string, () => React.ReactNode> = {
  billing: () => (
    <>
      <P className="slip-edge top-[26px] left-[70px] w-[300px] bg-paper px-7 pt-7 pb-10">
        <p className="text-center text-[20px] font-semibold">Annai Medicals</p>
        <div className="mt-5 grid gap-3.5 border-y border-dashed border-line py-5 text-[16px]"><Pair a="Paracetamol 650" b="₹64.00" /><Pair a="Cetirizine 10" b="₹38.00" /><Pair a="ORS sachet × 4" b="₹88.00" /></div>
        <Pair a="Total" b="₹190.00" className="mt-5 text-[26px] font-semibold tracking-[-0.03em]" />
        <svg viewBox="0 0 200 40" className="mt-6 h-11 w-full fill-ink" preserveAspectRatio="none"><path d="M0 0h4v40H0zM8 0h2v40H8zM14 0h6v40h-6zM24 0h2v40h-2zM30 0h4v40h-4zM40 0h2v40h-2zM46 0h8v40h-8zM58 0h2v40h-2zM64 0h4v40h-4zM74 0h6v40h-6zM84 0h2v40h-2zM90 0h2v40h-2zM98 0h8v40h-8zM110 0h2v40h-2zM116 0h4v40h-4zM126 0h2v40h-2zM132 0h6v40h-6zM144 0h2v40h-2zM150 0h4v40h-4zM158 0h8v40h-8zM170 0h2v40h-2zM176 0h4v40h-4zM186 0h2v40h-2zM192 0h8v40h-8z" /></svg>
      </P>
      {[["F9", "Pay", "top-[120px] left-[410px] bg-paper"], ["F10", "Save", "top-[246px] left-[438px] bg-green text-paper"]].map(([k, t, c]) => <P key={k} className={cn("grid h-[104px] w-[116px] content-center rounded-[20px] pl-5 shadow-[0_7px_0_var(--color-mint-2)]", c)}><b className="text-[30px] leading-none font-semibold">{k}</b><span className="mt-1.5 text-[16px]">{t}</span></P>)}
    </>
  ),
  inventory: () => (
    <>
      {([["01/27", 34, "bg-amber-pack", 6], ["02/27", 98, "bg-mint", 18], ["11/27", 162, "bg-mint-2 text-paper", 40], ["03/28", 226, "bg-green text-paper", 52], ["08/28", 290, "bg-green-deep text-paper", 64]] as const).map(([d, h, c, n], i) => (
        <motion.div key={d} variants={{ hide: { opacity: 0, height: 0 }, show: { opacity: 1, height: 90 + h * 0.86, transition: { duration: 0.8, ease } } }} style={{ left: 40 + i * 106 }} className={cn("num absolute bottom-[86px] w-[92px] rounded-t-[20px] px-3 pt-3.5 text-center", c)}><span className="block text-[18px] font-semibold">{d}</span><span className="block text-[14px]">{n} strips</span></motion.div>
      ))}
      <P className="right-[24px] bottom-[74px] left-[24px] h-3 rounded-full bg-ink" />
      <P className="bottom-[20px] left-[40px] flex items-center gap-2.5 text-[18px] font-medium"><span className="size-3.5 rounded-full bg-amber-pack" />Sell this one first</P>
    </>
  ),
  purchase: () => (
    <>
      <P className={cn(card, "top-[44px] left-[24px] w-[200px] -rotate-6 p-6")}><span className="rounded-[8px] bg-green px-2.5 py-1 text-[14px] font-semibold text-paper">CSV</span><span className="mt-5 grid gap-3">{[90, 70, 96, 60, 82].map((w) => <span key={w} className="h-2.5 rounded-full bg-soft-2" style={{ width: `${w}%` }} />)}</span></P>
      <svg viewBox="0 0 600 480" fill="none" className="absolute inset-0"><motion.path variants={line} d="M132 258C132 298 168 312 230 312" className="stroke-green" strokeWidth={3} strokeLinecap="round" /><motion.path variants={line} d="M218 300l14 12-14 12" className="stroke-green" strokeWidth={3} strokeLinecap="round" strokeLinejoin="round" /></svg>
      <P className={cn(card, "top-[92px] left-[248px] w-[326px] p-6 text-[17px]")}>
        <p className="text-[15px] text-ink-3">Kaveri Distributors</p>
        <Pair a="Paracetamol 650" b="100" className="mt-4" /><span className="mt-1 inline-block rounded-full bg-amber-wash px-2.5 py-0.5 text-[14px] font-medium text-amber">+10 free</span>
        <Pair a="Cefixime 200" b="40" className="mt-4" /><span className="mt-1 inline-block rounded-full bg-amber-wash px-2.5 py-0.5 text-[14px] font-medium text-amber">+4 free</span>
        <Pair a="Before GST" b="₹5,360.00" className="mt-5 border-t border-line pt-4 text-[20px]" />
      </P>
      <P className="top-[404px] left-[330px] flex items-center gap-2.5 rounded-full bg-green px-5 py-3 text-[17px] font-medium text-paper"><Icon name="check" />Matched by itself</P>
    </>
  ),
  catalogue: () => (
    <>
      <svg viewBox="0 0 600 480" fill="none" className="absolute inset-0">{["M300 240L132 96", "M300 240L474 110", "M300 240L118 382", "M300 240L482 372"].map((d) => <motion.path key={d} variants={line} d={d} className="stroke-mint-2" strokeWidth={3} />)}</svg>
      <P className="top-[142px] left-[202px] grid size-[196px] place-items-center rounded-full bg-green text-center text-paper shadow-float"><span><b className="block text-[26px] leading-tight font-semibold">Cetirizine</b><span className="text-[19px] text-mint">10 mg</span></span></P>
      {[["Zerinova 10", "top-[62px] left-[44px]"], ["Norhista 10", "top-[76px] left-[398px]"], ["Alerzine 10", "top-[352px] left-[30px]"], ["Cetrival 10", "top-[340px] left-[404px]"]].map(([n, c]) => <P key={n} className={cn(card, "flex h-[66px] w-[166px] items-center justify-center text-[18px] font-medium", c)}>{n}</P>)}
    </>
  ),
  wholesale: () => (
    <>
      <motion.svg variants={{ hide: { x: -220, opacity: 0 }, show: { x: 0, opacity: 1, transition: { duration: 1.1, ease } } }} viewBox="0 0 420 220" className="absolute top-[34px] left-[78px] w-[440px]">
        <path d="M6 24a16 16 0 0 1 16-16h222a16 16 0 0 1 16 16v148H6z" className="fill-green" /><path d="M268 58h74a18 18 0 0 1 15 8l44 62a18 18 0 0 1 3 10v34H268z" className="fill-mint" /><path d="M286 74h50a8 8 0 0 1 7 4l30 44h-87z" className="fill-paper" />
        <path d="M112 62h42v26h26v42h-26v26h-42v-26H86V88h26z" className="fill-paper" transform="translate(27 22) scale(.8)" />
        {[82, 336].map((x) => <g key={x}><circle cx={x} cy="178" r="32" className="fill-ink" /><circle cx={x} cy="178" r="13" className="fill-soft-2" /></g>)}
      </motion.svg>
      <P className="top-[268px] right-[40px] left-[40px] h-1.5 rounded-full bg-mint-2" />
      <P className={cn(card, "top-[312px] right-[60px] left-[60px] p-6 text-[18px]")}><Pair a="Credit used" b="₹42,300 of ₹60,000" /><span className="mt-4 block h-4 overflow-hidden rounded-full bg-soft-2"><motion.span variants={{ hide: { width: 0 }, show: { width: "70.5%", transition: { duration: 1, ease } } }} className="block h-full rounded-full bg-green" /></span></P>
    </>
  ),
  gst: () => (
    <>
      <svg viewBox="0 0 600 480" fill="none" className="absolute inset-0">
        <circle cx="236" cy="226" r="150" className="stroke-mint" strokeWidth={44} /><motion.path variants={{ hide: { pathLength: 0 }, show: { pathLength: 1, transition: { duration: 1.2, ease } } }} d="M236 76a150 150 0 0 1 0 300" className="stroke-green" strokeWidth={44} />
      </svg>
      <P className="top-[176px] left-[136px] w-[200px] text-center"><b className="num block text-[54px] leading-none font-semibold tracking-[-0.04em]">214</b><span className="mt-1.5 block text-[17px] text-ink-2">invoices</span></P>
      <P className={cn(card, "top-[70px] left-[398px] px-6 py-4 text-[18px]")}><span className="flex items-center gap-2.5"><i className="size-3.5 rounded-full bg-green" />CGST</span><span className="mt-2 flex items-center gap-2.5"><i className="size-3.5 rounded-full bg-mint" />SGST</span></P>
      <P className="top-[330px] left-[376px] rounded-[18px] bg-ink px-7 py-4 text-[20px] font-semibold text-paper">JSON</P><P className="top-[372px] left-[484px] rounded-[18px] bg-paper px-6 py-4 text-[20px] font-semibold shadow-float">CSV</P>
    </>
  ),
  accounting: () => (
    <>
      <svg viewBox="0 0 600 480" fill="none" className="absolute inset-0 stroke-ink" strokeWidth={7} strokeLinecap="round"><motion.path variants={line} d="M300 62v344M214 410h172" /><motion.path variants={line} d="M120 104h360" /><motion.path variants={line} strokeWidth={3} d="M120 104l-66 176M120 104l66 176M480 104l-66 176M480 104l66 176" /><circle cx="300" cy="62" r="11" className="fill-green stroke-none" /></svg>
      {[["Debit", "left-[30px]", [["Cash", "bg-green text-paper h-[58px]"], ["UPI", "bg-mint h-[66px]"]]], ["Credit", "left-[390px]", [["Sales", "bg-green text-paper h-[94px]"], ["GST", "bg-amber-pack h-[30px]"]]]].map(([t, c, blocks]) => (
        <P key={t as string} className={cn("top-[150px] w-[180px]", c as string)}>
          <span className="mx-auto block w-[92px] pt-[4px] text-center text-[17px] font-semibold">{(blocks as string[][]).map(([n, k]) => <span key={n} className={cn("mb-0.5 grid place-items-center rounded-[10px]", k)}>{n}</span>)}</span>
          <span className="block h-[34px] rounded-b-full bg-ink" /><span className="num mt-3 block text-center text-[17px]"><span className="text-ink-2">{t as string}</span> <b className="font-semibold">₹109.20</b></span>
        </P>
      ))}
    </>
  ),
  compliance: () => (
    <>
      <svg viewBox="0 0 600 480" fill="none" className="absolute inset-0"><motion.path variants={{ hide: { opacity: 0, y: 30 }, show: { opacity: 1, y: 0, transition: { duration: 0.8, ease } } }} d="M208 36l150 52v118c0 104-66 172-150 204-84-32-150-100-150-204V88z" className="fill-green" /><motion.path variants={line} d="M144 220l46 46 88-92" className="stroke-mint" strokeWidth={22} strokeLinecap="round" strokeLinejoin="round" /></svg>
      <P className={cn(card, "top-[176px] left-[312px] w-[264px] p-6 text-[17px]")}><p className="font-semibold">Schedule H1 register</p>{["Prescription 118", "Prescription 121"].map((x) => <p key={x} className="mt-3 flex items-center gap-3 border-t border-line pt-3"><Icon name="check" className="size-5 text-green" />{x}</p>)}<Pair a="Missing details" b="0" className="mt-3 border-t border-line pt-3" /></P>
    </>
  ),
  customers: () => (
    <>
      <P className="top-[30px] left-[34px] grid size-[96px] place-items-center rounded-full bg-green text-[30px] font-semibold text-paper">MK</P>
      <P className="top-[34px] left-[152px] w-[360px] rounded-[30px] rounded-tl-[6px] bg-paper p-6 text-[20px] leading-snug shadow-float">Your Metformin 500 will run out tomorrow. Shall we keep it ready?</P>
      <P className="top-[196px] right-[40px] rounded-[30px] rounded-br-[6px] bg-green px-7 py-5 text-[20px] text-paper">Yes, please</P>
      <P className={cn(card, "top-[312px] left-[60px] w-[480px] p-6")}><span className="flex justify-between text-[17px]"><span className="font-medium">60 tablets, 2 a day</span><span className="text-ink-2">2 left</span></span><span className="mt-4 flex gap-1.5">{Array.from({ length: 15 }, (_, i) => <span key={i} className={cn("h-9 flex-1 rounded-full", i < 14 ? "bg-soft-2" : "bg-amber-pack")} />)}</span></P>
    </>
  ),
  reports: () => (
    <>
      <P className="top-[24px] left-[44px]"><span className="text-[18px] text-ink-2">Sales today, all branches</span><b className="num block text-[66px] leading-[1.1] font-semibold tracking-[-0.045em]">₹1,84,250</b></P>
      <svg viewBox="0 0 600 480" fill="none" className="absolute inset-0">
        {[110, 160, 128, 196, 150, 224, 262].map((h, i) => <motion.rect key={i} x={44 + i * 74} width={58} rx={14} variants={{ hide: { height: 0, y: 440 }, show: { height: h, y: 440 - h, transition: { duration: 0.8, ease } } }} className={i === 6 ? "fill-green" : "fill-mint"} />)}
        <motion.path variants={line} d="M73 306C110 270 120 256 147 256S190 292 221 288 270 226 295 220 340 262 369 262 416 200 443 192 490 160 517 152" className="stroke-amber-pack" strokeWidth={6} strokeLinecap="round" />
      </svg>
      <P className="top-[60px] right-[34px] rounded-full bg-paper px-5 py-2.5 text-[18px] font-medium shadow-float">21.4% margin</P>
    </>
  ),
  administration: () => (
    <>
      {([["Bill at the counter", true, "top-[34px]"], ["Give up to 5% off", true, "top-[134px]"], ["Change a price", false, "top-[234px]"]] as const).map(([t, on, top]) => (
        <P key={t} className={cn(card, "right-[40px] left-[40px] flex h-[86px] items-center justify-between px-7 text-[21px] font-medium", top)}><span>{t}</span><span className={cn("flex h-10 w-[70px] rounded-full p-1", on ? "justify-end bg-green" : "bg-soft-2")}><span className="size-8 rounded-full bg-paper shadow-float" /></span></P>
      ))}
      <P className="top-[354px] right-[40px] left-[40px] flex h-[86px] items-center gap-4 rounded-card bg-amber-wash px-7 text-[19px] text-amber"><Icon name="lock" className="size-8 shrink-0" /><span className="font-medium">12% off, waiting for a manager</span></P>
    </>
  ),
  "offline-desktop": () => (
    <>
      {[0, 1, 2].map((i) => <P key={i} className={cn("w-[250px]", ["top-[150px] left-[34px]", "top-[116px] left-[58px]", "top-[82px] left-[82px]"][i])}><span className={cn(card, "block h-[200px] p-6 text-[17px]", i < 2 && "*:invisible")}><span className="flex items-center gap-2.5 font-medium"><Icon name="check" className="size-5 text-green" />Bill saved</span><span className="mt-5 grid gap-3">{[80, 60, 92].map((w) => <span key={w} className="h-2.5 rounded-full bg-soft-2" style={{ width: `${w}%` }} />)}</span><span className="num mt-5 block text-[26px] font-semibold">₹127.08</span></span></P>)}
      <svg viewBox="0 0 600 480" fill="none" className="absolute inset-0"><motion.path variants={line} d="M350 200H416" className="stroke-mint-2" strokeWidth={5} strokeLinecap="round" /></svg>
      <P className="top-[118px] left-[424px] grid size-[150px] place-items-center rounded-full bg-amber-wash text-amber"><Icon name="wifiOff" className="size-[76px]" /></P>
      <P className="top-[386px] left-[82px] flex items-center gap-3 rounded-full bg-green px-7 py-4 text-[19px] font-medium text-paper">3 bills wait, then send once</P>
    </>
  ),
};

export function ModuleArt({ slug }: { slug: string }) {
  const Picture = art[slug];
  return Picture ? <Picture /> : null;
}

const extra: Record<string, string> = {
  compliance: "M9 4h6v3H9zM15 5h3v16H6V5h3M9 14l2 2 4-4",
  catalogue: "M10.5 20.5l10-10a4.95 4.95 0 1 0-7-7l-10 10a4.95 4.95 0 1 0 7 7zM8.5 8.5l7 7",
  "offline-desktop": "M4 4l16 16M3 9.5A13 13 0 018 6.400M13 6a13 13 0 018 3.500M10 16.500a3 3 0 014 0",
};
const iconOf = (slug: string) => extra[slug] ?? menu.find((m) => m.slug === slug)?.d ?? "";

export function ModuleIcon({ slug, className }: { slug: string; className?: string }) {
  return (
    <span aria-hidden className={cn("grid size-12 shrink-0 place-items-center rounded-[16px]", className)}>
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.7} strokeLinecap="round" strokeLinejoin="round" className="size-6"><path d={iconOf(slug)} /></svg>
    </span>
  );
}
