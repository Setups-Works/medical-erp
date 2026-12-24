"use client";

import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/Button";
import { Segmented } from "@/components/ui/Segmented";
import { site } from "@/content/site";
import { cn } from "@/lib/cn";

const KINDS = [{ value: "Medical shop", label: "Medical shop" }, { value: "Distributor", label: "Distributor" }, { value: "Both", label: "Both" }] as const;
type Errors = Partial<Record<"name" | "business" | "phone", string>>;
const box = "mt-2 w-full rounded-row bg-paper px-4 py-3.5 text-[17px] outline-none shadow-[inset_0_0_0_1px_var(--color-line)] focus:shadow-[inset_0_0_0_2px_var(--color-green)]";

/**
 * Prepares a message on the visitor's own device: their mail app if a contact address is set, otherwise text to copy.
 * Nothing is posted anywhere (AGENTS.md: no API routes; a lead endpoint would live in the backend).
 */
export function EnquiryForm({ subject, button }: { subject: string; button: string }) {
  const [kind, setKind] = useState<(typeof KINDS)[number]["value"]>("Medical shop");
  const [errors, setErrors] = useState<Errors>({});
  const [message, setMessage] = useState("");
  const [copied, setCopied] = useState(false);

  const formRef = useRef<HTMLFormElement>(null);

  // The name typed on the sign at the end of a page comes along in the address.
  useEffect(() => {
    const shop = new URLSearchParams(window.location.search).get("business");
    const field = formRef.current?.elements.namedItem("business");
    if (shop && field instanceof HTMLInputElement && !field.value) field.value = shop.slice(0, 80);
  }, []);

  const submit = (e: React.FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const form = e.currentTarget;
    const data = new FormData(form);
    const get = (k: string) => String(data.get(k) ?? "").trim();
    const digits = get("phone").replace(/\D/g, "").replace(/^(?:91|0)(?=\d{10}$)/, "");
    const next: Errors = {
      ...(!get("name") && { name: "Enter your name." }),
      ...(!get("business") && { business: "Enter the name of your business." }),
      ...(!/^[6-9]\d{9}$/.test(digits) && { phone: "That needs 10 digits, starting with 6 to 9." }),
    };
    setErrors(next);
    const first = Object.keys(next)[0];
    if (first) return (form.elements.namedItem(first) as HTMLInputElement | null)?.focus();
    const text = [subject, "", `Name: ${get("name")}`, `Business: ${get("business")} (${kind})`, `City: ${get("city") || "not given"}`, `Mobile: ${digits}`, "", get("note")].join("\n").trim();
    setMessage(text);
    setCopied(false);
    if (site.email) window.location.href = `mailto:${site.email}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(text)}`;
  };

  if (message) {
    return (
      <div className="rounded-panel bg-soft p-6 sm:p-9" aria-live="polite">
        <h2 className="h-card">{site.email ? "Just press send in your mail app" : "Your message is ready"}</h2>
        <p className="mt-2 text-ink-2">{site.email ? `It should have opened in your mail app. If not, copy it and send it to ${site.email}.` : <>Copy it and send it to us through <a href={site.companyUrl} className="font-medium text-green underline underline-offset-4">{site.companyUrl.replace("https://", "")}</a>.</>}</p>
        <pre className="mt-5 rounded-row bg-paper p-4 font-sans text-[16px] whitespace-pre-wrap">{message}</pre>
        <div className="mt-5 flex flex-wrap gap-3">
          <Button onClick={() => navigator.clipboard.writeText(message).then(() => setCopied(true), () => setCopied(false))}>{copied ? "Copied" : "Copy message"}</Button>
          <Button variant="outline" onClick={() => setMessage("")}>Change something</Button>
        </div>
      </div>
    );
  }

  const field = (name: "name" | "business" | "phone" | "city", label: string, props: React.ComponentProps<"input"> = {}) => {
    const error = name === "city" ? undefined : errors[name];
    return (
      <div>
        <label htmlFor={name} className="font-medium">{label}</label>
        <input id={name} name={name} aria-invalid={error ? true : undefined} aria-describedby={error ? `${name}-error` : undefined} className={cn(box, error && "shadow-[inset_0_0_0_2px_var(--color-red)]")} {...props} />
        {error && <p id={`${name}-error`} className="mt-1.5 text-[15px] text-red">{error}</p>}
      </div>
    );
  };
  return (
    <form ref={formRef} onSubmit={submit} noValidate className="grid gap-5 rounded-panel bg-soft p-6 sm:p-9">
      <div><p className="mb-2 font-medium">Your business</p><Segmented label="Type of business" options={KINDS} value={kind} onChange={setKind} /></div>
      <div className="grid gap-5 sm:grid-cols-2">
        {field("name", "Name", { autoComplete: "name" })}
        {field("phone", "Mobile", { type: "tel", inputMode: "tel", autoComplete: "tel" })}
        {field("business", "Business name", { autoComplete: "organization" })}
        {field("city", "City (optional)", { autoComplete: "address-level2" })}
      </div>
      <label className="block font-medium">Anything we should know? (optional)<textarea name="note" rows={4} className={cn(box, "resize-y font-normal")} /></label>
      <p className="text-[15px] text-ink-3">Keep patient names and prescriptions out of this, please.</p>
      <Button type="submit" className="justify-self-start">{button}</Button>
    </form>
  );
}
