import type { Metadata } from "next";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";
import { RolesTabs } from "@/components/RolesTabs";

export const metadata: Metadata = {
  title: "Solutions by role",
  description: "What Marunthagam gives the owner, billing operator, inventory manager, accountant and wholesale distributor.",
};

export default function SolutionsPage() {
  return (
    <>
      <PageHero
        eyebrow="Solutions"
        title={[{ text: "The right screen for " }, { text: "the person at it", sun: true }]}
        lead="A pharmacy is run by several people with different jobs. Marunthagam shows each of them what they need and hides what they shouldn't touch."
        secondary={{ label: "All features", href: "/features/" }}
      />
      <section className="sec" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <RolesTabs />
        </div>
      </section>
      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>Permissions, not job titles</Eyebrow>
          <h2 className="h2">Each person gets exactly the access they need</h2>
          <p className="lead">Roles are built from fine-grained permissions, so a billing operator can bill without seeing margins or deleting masters. Discount limits, approvals and branch access are all settings, not code.</p>
        </div>
      </section>
      <CtaBand />
    </>
  );
}
