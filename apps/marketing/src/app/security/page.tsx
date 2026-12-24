import type { Metadata } from "next";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";
import { Principles } from "@/components/Principles";

export const metadata: Metadata = {
  title: "Security",
  description: "Tenant isolation, permissions, audit trail, encryption and immutable posted documents: how Marunthagam protects your pharmacy's data.",
};

const controls = [
  { t: "Your data stays yours", d: "Every row belongs to one business. Isolation is enforced by the database itself, and every new endpoint is tested against cross-tenant access." },
  { t: "Permissions, not job titles", d: "Roles are built from fine-grained permissions, so a billing operator can bill without seeing margins or deleting masters." },
  { t: "A trail behind every change", d: "Masters and every posted document record who changed what, when, at which branch, with the before and after." },
  { t: "Encrypted in transit and at rest", d: "TLS on every connection; the cloud database, file storage and backups are encrypted, and so is the desktop app's local database." },
  { t: "Passwords done properly", d: "Passwords are stored with Argon2id, repeated failed logins lock the account for a while, and two-factor sign-in for admins is on the way." },
  { t: "Daily encrypted backups", d: "Backups run every day and restores are rehearsed, so a bad day stays a bad day, not a lost year." },
  { t: "No duplicate bills, ever", d: "Money and stock actions carry an idempotency key, so a retry or a flaky network can't create a second bill." },
  { t: "Signed desktop updates", d: "The counter app installs only signed builds, over HTTPS, with its own sandboxing turned on." },
  { t: "No patient data in logs", d: "Logs never contain passwords, tokens, patient names or prescription content; phone numbers are masked." },
];

export default function SecurityPage() {
  return (
    <>
      <PageHero
        eyebrow="Security & data integrity"
        title={[{ text: "Built so your money, stock and data " }, { text: "stay right", sun: true }]}
        lead="A pharmacy runs on trust: in its stock, its books and its records. These are the rules Marunthagam is built on, not features we bolted on later."
        primary={{ label: "Ask a security question", href: "/contact/" }}
      />

      <Principles withHeader={false} />

      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>Controls</Eyebrow>
          <h2 className="h2">What protects your pharmacy, layer by layer</h2>
          <div className="grid-auto" style={{ marginTop: 48 }}>
            {controls.map((c) => (
              <article key={c.t} className="card fcard lift reveal">
                <div className="fcard__icon">
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                    <path d="M12 3l8 4v5c0 5-3.5 8-8 9-4.5-1-8-4-8-9V7z" />
                  </svg>
                </div>
                <h3>{c.t}</h3>
                <p className="body">{c.d}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <CtaBand title="Questions from your CA or IT person? We'll answer them." secondary={{ label: "Offline billing", href: "/offline/" }} />
    </>
  );
}
