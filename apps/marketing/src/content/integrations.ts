import type { IconName } from "@/components/ui/Icon";

export type Integration = { t: string; d: string; icon: IconName; href?: string; group: "Counter" | "Messages" | "Tax and books" | "Your systems"; status: "Built" | "Planned" };

/* Status from docs/planning/CURRENT_STATE.md. "Built" = the code exists and is being tested. */
export const integrations: Integration[] = [
  { t: "Barcode scanners", icon: "search", d: "USB scanners that act as a keyboard.", group: "Counter", status: "Built" },
  { t: "Thermal and A4 printers", icon: "printer", d: "2 and 3 inch rolls, A5 and A4.", group: "Counter", status: "Built" },
  { t: "UPI QR", icon: "send", d: "A code with the exact amount, on screen or on the bill.", group: "Counter", status: "Built" },
  { t: "Cash drawer and pole display", icon: "box", d: "Opened and updated by the desktop app.", group: "Counter", status: "Built" },
  { t: "WhatsApp Business", icon: "chat", d: "Your own number through Meta’s Cloud API.", group: "Messages", status: "Built" },
  { t: "SMS", icon: "bell", d: "Your registered DLT templates.", group: "Messages", status: "Built" },
  { t: "Email", icon: "send", d: "Bills, reports and alerts.", group: "Messages", status: "Built" },
  { t: "Tally", icon: "file", d: "Ledgers and vouchers as XML.", group: "Tax and books", status: "Built" },
  { t: "Zoho Books", icon: "file", d: "Sync for businesses that keep their books there.", group: "Tax and books", status: "Built" },
  { t: "GST files", icon: "file", href: "/features/gst/", d: "Files for the portal, and the portal’s own file back in.", group: "Tax and books", status: "Built" },
  { t: "e-Invoice and e-way bill", icon: "link", d: "Direct connection through a GST provider.", group: "Tax and books", status: "Planned" },
  { t: "Distributor files", icon: "move", href: "/features/purchase/", d: "CSV and Excel purchase files, matched to your items.", group: "Your systems", status: "Built" },
  { t: "Your old software", icon: "move", href: "/import/", d: "Medicines, people and stock from its Excel or CSV export.", group: "Your systems", status: "Built" },
  { t: "Single sign-on", icon: "key", d: "Microsoft Entra ID and Google Workspace.", group: "Your systems", status: "Built" },
  { t: "API and webhooks", icon: "code", href: "/developers/", d: "Keys, documentation and events for your developers.", group: "Your systems", status: "Built" },
  { t: "ABHA e-prescriptions", icon: "pill", d: "Receive prescriptions through the ABDM network.", group: "Your systems", status: "Planned" },
];
