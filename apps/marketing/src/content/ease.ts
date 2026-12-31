import type { IconName } from "@/components/ui/Icon";

/**
 * Size of the ready medicine list, as given by the owner. It is searched through an outside data service (docs/product/FEATURES.md, INT-12), which
 * itself publishes a larger number of medicines (read 24 December 2026) but no count of brands. The owner doesn't want the service named on the site.
 */
export const medicineList = { medicines: 250_000, brands: 100 };
export const plus = (n: number) => `${n.toLocaleString("en-US")}+`;

/** What makes daily work quicker, module by module or not. Shown in the Features menu, the footer and on /features. */
export const ease: { label: string; note: string; href: string; icon: IconName }[] = [
  { label: "Medicine list", note: `${plus(medicineList.medicines)} medicines to pick from`, href: "/medicines/", icon: "pill" },
  { label: "Universal search", note: "Find anything with Ctrl K", href: "/search/", icon: "search" },
  { label: "Keyboard", note: "Work without the mouse", href: "/keyboard/", icon: "keyboard" },
  { label: "Languages", note: "English, Tamil and Hindi", href: "/languages/", icon: "globe" },
];

/** Larger features with a page of their own. In the Features menu, the footer, the sitemap and on /features. */
export const extras: typeof ease = [
  { label: "AI assistant", note: "Ask your shop a question", href: "/assistant/", icon: "spark" },
  { label: "Switch from other software", note: "Bring your lists and stock over", href: "/import/", icon: "move" },
  { label: "Developer API", note: "Connect your own programs", href: "/developers/", icon: "code" },
  { label: "Integrations", note: "Printers, WhatsApp, Tally and more", href: "/integrations/", icon: "link" },
];
