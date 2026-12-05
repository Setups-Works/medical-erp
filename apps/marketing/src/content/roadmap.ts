/* Phases from docs/planning/PHASES.md. Planning targets, not promises. */
export type Phase = { id: string; name: string; when: string; goal: string; milestone?: string; items: string[] };

export const phases: Phase[] = [
  { id: "P0", name: "Foundation", when: "Nov 2026", goal: "Everyone understands the product and the architecture; the repo, design and requirements are ready.", items: ["Product and architecture docs", "Design system and wireframes", "Test strategy and GST test vectors", "Repository, CI and cloud set-up"] },
  { id: "P1", name: "Platform core", when: "Dec 2026 – Jan 2027", goal: "Sign in, tenants, roles and a live staging environment.", items: ["Sign-up and guided onboarding", "Users, roles and permissions", "Sign-in with refresh-token rotation", "CI/CD and staging"] },
  { id: "P2", name: "Masters", when: "Jan 2027", goal: "The records everything else depends on.", items: ["Companies and branches", "Medicine (item) master with schedules and barcodes", "Suppliers, customers and retailers", "Audit log viewer"] },
  { id: "P3", name: "Purchase and inventory", when: "Feb – Mar 2027", goal: "Purchases create correct, batch-wise stock.", items: ["Purchase entry and distributor CSV import", "Batch, expiry and FEFO", "Schemes and free quantity", "Import from your current software"] },
  { id: "P4", name: "Retail POS and returns", when: "Mar – Apr 2027", goal: "Counter billing on web and desktop.", milestone: "Retail MVP", items: ["Keyboard-first billing", "Prescription capture for Schedule drugs", "Printing and WhatsApp/SMS sharing", "Sales returns and credit notes"] },
  { id: "P5", name: "Wholesale, finance and offline", when: "Apr – Jun 2027", goal: "Wholesale ordering, accounts and safe offline billing.", milestone: "Pilot-ready", items: ["Orders, price lists and credit control", "e-Invoice and e-way bill", "Offline desktop billing with safe sync", "Ledgers, outstanding and ageing"] },
  { id: "P6", name: "Pilot and GST returns", when: "Jun – Jul 2027", goal: "Three pilot pharmacies live, with GST exports.", milestone: "3 pilot pharmacies", items: ["Two retail and one wholesale pilot", "GSTR-1 and GSTR-3B exports", "Feedback loop with pilot owners"] },
  { id: "P7", name: "Growth", when: "Aug 2027 onwards", goal: "Reach beyond the counter.", items: ["Owner mobile app", "Field sales app", "AI assistant (read-only)", "Hindi and Tamil"] },
];
