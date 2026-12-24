"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { Button, ButtonLink } from "@/components/ui/Button";
import { cta } from "@/content/site";
import { StreetScene } from "@/features/StreetScene";

/** The end of a page: type your shop's name and it appears on a sign in the street. The name goes along to the early list form. */
export function CtaBand({ title = "Save your shop a place", text = "We are opening to a small group first, so each one gets proper help with moving over.", second = { label: "Try billing", href: "/demo/" } }: { title?: string; text?: string; second?: { label: string; href: string } }) {
  const [name, setName] = useState("");
  const router = useRouter();
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const shop = name.trim();
    router.push(shop ? `${cta.href}?business=${encodeURIComponent(shop)}` : cta.href);
  };
  return (
    <section className="wrap py-16 md:py-24">
      <div className="overflow-hidden rounded-panel bg-green-wash">
        <div className="grid gap-7 px-6 pt-10 pb-7 sm:px-12 lg:grid-cols-[minmax(0,6fr)_minmax(0,5fr)] lg:items-end lg:gap-[5vw]">
          <div>
            <SplitHeading className="h-section max-w-[16ch] text-[clamp(2.3rem,5vw,4.3rem)]!">{title}</SplitHeading>
            <p className="lead mt-4 max-w-[46ch]">{text}</p>
          </div>
          <form action={cta.href} onSubmit={submit}>
            <label htmlFor="cta-shop" className="font-medium">What’s your shop called?</label>
            <div className="mt-2.5 flex flex-col gap-2 rounded-[28px] bg-paper p-2 focus-within:shadow-[inset_0_0_0_2px_var(--color-green)] sm:flex-row sm:rounded-full">
              <input id="cta-shop" name="business" value={name} onChange={(e) => setName(e.target.value)} maxLength={28} autoComplete="organization" placeholder="Type it and look at the sign" className="h-12 min-w-0 grow bg-transparent px-4 text-[17px] outline-none placeholder:text-ink-3" />
              <Button type="submit" className="shrink-0">{cta.label}</Button>
            </div>
            <ButtonLink href={second.href} variant="outline" className="mt-3 bg-paper">{second.label}</ButtonLink>
          </form>
        </div>
        <StreetScene name={name} />
      </div>
    </section>
  );
}
