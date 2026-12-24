import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { SlidePanels, type SlidePanel } from "@/components/layout/SlidePanels";
import type { IconName } from "@/components/ui/Icon";
import { ButtonLink } from "@/components/ui/Button";
import { moduleBySlug } from "@/content/modules";
import { roles } from "@/content/roles";
import { RolesDemo } from "@/features/demos/RolesDemo";
import { ArtStage } from "@/features/home/ArtStage";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("By role", "Find your job in the pharmacy and see which parts of the day get easier.", "/roles/");

const looks: Record<string, [IconName, string]> = { owner: ["eye", "reports"], counter: ["keyboard", "billing"], pharmacist: ["pill", "compliance"], stock: ["box", "inventory"], accounts: ["file", "accounting"], distributor: ["move", "wholesale"] };
const panels: SlidePanel[] = roles.map((r) => ({
  name: r.name, icon: looks[r.id]![0], title: r.title, text: r.lead, points: r.points.slice(0, 3),
  links: r.links.map((s) => ({ label: moduleBySlug(s)!.name, href: `/features/${s}/` })), art: <ArtStage slug={looks[r.id]![1]} />,
}));

export default function RolesPage() {
  return (
    <>
      <PageHero title="Six people, one system" lead="Each person signs in to their own dashboard and sees only what their work needs. Find yours." stage={<SlidePanels panels={panels} label="Roles" />} />
      <Section title="Who may do what is up to you" text="Choose a role to see a sample. In the app you set every line." action={<ButtonLink href="/features/administration/" variant="outline">Administration</ButtonLink>} className="pt-0 md:pt-0"><RolesDemo /></Section>
      <CtaBand />
    </>
  );
}
