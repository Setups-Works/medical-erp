"use client";

import { useState } from "react";
import { contactEmail } from "@/content/site";
import { ArrowIcon } from "./ArrowIcon";

/*
 * Phase 1 contact (LANDING_PAGE.md §5): no backend yet, so the form builds an email and opens the visitor's mail app.
 * Phase 2 posts to marunthagam-api `POST /api/v1/public/demo-requests`, never to a Next.js route.
 */
const KINDS = ["Medical shop", "Pharmacy chain", "Distributor", "Other"] as const;
type Fields = { name: string; business: string; phone: string; email: string; city: string; message: string };
type Errors = Partial<Record<keyof Fields, string>>;

const PHONE = /^(\+91[\s-]?)?[6-9]\d{4}[\s-]?\d{5}$/;
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function validate(f: Fields): Errors {
  const e: Errors = {};
  if (f.name.trim().length < 2) e.name = "Please tell us your name.";
  if (f.business.trim().length < 2) e.business = "Please add your pharmacy or business name.";
  if (!PHONE.test(f.phone.trim())) e.phone = "Enter a 10-digit Indian mobile number.";
  if (f.email.trim() && !EMAIL.test(f.email.trim())) e.email = "That email doesn't look right.";
  return e;
}

export function ContactForm({ purpose = "demo" }: { purpose?: "demo" | "pilot" }) {
  const [kind, setKind] = useState<(typeof KINDS)[number]>("Medical shop");
  const [f, setF] = useState<Fields>({ name: "", business: "", phone: "", email: "", city: "", message: "" });
  const [errors, setErrors] = useState<Errors>({});
  const [done, setDone] = useState(false);

  const set = (k: keyof Fields) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    setF((prev) => ({ ...prev, [k]: e.target.value }));
    if (errors[k]) setErrors((prev) => ({ ...prev, [k]: undefined }));
  };

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const errs = validate(f);
    setErrors(errs);
    if (Object.keys(errs).length) return;
    const subject = purpose === "pilot" ? `Marunthagam pilot application: ${f.business}` : `Marunthagam demo request: ${f.business}`;
    const body = [
      `Name: ${f.name}`,
      `Business: ${f.business} (${kind})`,
      `Phone: ${f.phone}`,
      f.email ? `Email: ${f.email}` : "",
      f.city ? `City: ${f.city}` : "",
      "",
      f.message,
    ]
      .filter((l, i) => l !== "" || i === 5)
      .join("\n");
    window.location.href = `mailto:${contactEmail}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`;
    setDone(true);
  };

  if (done) {
    return (
      <div className="card form">
        <div className="form__done">
          <div className="tick">
            <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" aria-hidden="true">
              <path d="M5 12.5l4.5 4.5L19 7.5" />
            </svg>
          </div>
          <h3 className="h3">Your email is ready to send</h3>
          <p className="body" style={{ marginTop: 8 }}>
            We opened your email app with the details filled in. Press send there and we&apos;ll get back to you. Nothing opened? Write to <a href={`mailto:${contactEmail}`} style={{ textDecoration: "underline" }}>{contactEmail}</a>.
          </p>
          <button type="button" className="btn btn--ghost" style={{ marginTop: 18 }} onClick={() => setDone(false)}>
            Edit details
          </button>
        </div>
      </div>
    );
  }

  const field = (k: keyof Fields, label: string, props: React.InputHTMLAttributes<HTMLInputElement> = {}) => (
    <div className="field" data-invalid={errors[k] ? "true" : undefined}>
      <label htmlFor={`f-${purpose}-${k}`}>{label}</label>
      <input
        id={`f-${purpose}-${k}`}
        value={f[k]}
        onChange={set(k)}
        aria-invalid={errors[k] ? true : undefined}
        aria-describedby={errors[k] ? `e-${purpose}-${k}` : undefined}
        {...props}
      />
      {errors[k] ? (
        <span className="field__err" id={`e-${purpose}-${k}`}>
          {errors[k]}
        </span>
      ) : null}
    </div>
  );

  return (
    <form className="card form" onSubmit={submit} noValidate>
      <div className="field">
        <span style={{ fontSize: 13, fontWeight: 600, color: "var(--ink-2)" }} id={`kind-${purpose}`}>
          You run a…
        </span>
        <div className="seg" role="group" aria-labelledby={`kind-${purpose}`}>
          {KINDS.map((k) => (
            <button type="button" key={k} aria-pressed={k === kind} onClick={() => setKind(k)}>
              {k}
            </button>
          ))}
        </div>
      </div>
      <div className="form__row">
        {field("name", "Your name", { autoComplete: "name" })}
        {field("business", "Pharmacy / business name", { autoComplete: "organization" })}
      </div>
      <div className="form__row">
        {field("phone", "Mobile number", { type: "tel", inputMode: "tel", autoComplete: "tel", placeholder: "98765 43210" })}
        {field("email", "Email (optional)", { type: "email", autoComplete: "email" })}
      </div>
      {field("city", "City (optional)", { autoComplete: "address-level2" })}
      <div className="field">
        <label htmlFor={`f-${purpose}-message`}>{purpose === "pilot" ? "Tell us about your setup" : "What would you like to see?"}</label>
        <textarea
          id={`f-${purpose}-message`}
          value={f.message}
          onChange={set("message")}
          placeholder={purpose === "pilot" ? "Branches, counters, current software…" : "e.g. counter billing, purchase import, GST exports"}
        />
      </div>
      <button type="submit" className="btn btn--sun" style={{ justifySelf: "start" }}>
        <ArrowIcon size={16} />
        {purpose === "pilot" ? "Apply for the pilot" : "Request a demo"}
      </button>
      <p style={{ fontSize: 13, color: "var(--muted)" }}>
        This opens your email app with your details filled in; nothing is stored on this site. Please don&apos;t include patient or
        prescription details.
      </p>
    </form>
  );
}
