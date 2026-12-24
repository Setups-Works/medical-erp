import { Section } from "@/components/layout/Section";
import { ButtonLink } from "@/components/ui/Button";
import { AssistantDemo } from "@/features/assistant/AssistantDemo";
import { ApiDemo } from "@/features/developers/ApiDemo";
import { SwitchDemo } from "@/features/move/SwitchDemo";

/** Home sections of the three larger extras. Each has a page of its own (content/ease.ts, `extras`). */
export const HomeAssistant = () => (
  <Section id="home-assistant" title="Ask your shop a question" text="An AI assistant that reads your records and changes nothing." note="ai" action={<ButtonLink href="/assistant/">Meet the assistant</ButtonLink>}><AssistantDemo /></Section>
);

export const HomeSwitch = () => (
  <Section id="home-import" title="Switch without retyping" text="Bring your lists from other software as Excel or CSV." note="makers" action={<ButtonLink href="/import/">How switching works</ButtonLink>}><SwitchDemo /></Section>
);

export const HomeApi = () => (
  <Section id="home-developers" title="Open to your own programs" text="Give each program a key that opens only what it needs." action={<ButtonLink href="/developers/">For developers</ButtonLink>}><ApiDemo /></Section>
);
