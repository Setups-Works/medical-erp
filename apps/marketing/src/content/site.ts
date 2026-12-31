import { ease, extras } from "./ease";

/*
 * Name, links and menus of the whole site. Copy rules (docs/product/MARKETING_SITE.md): no invented customers, ratings,
 * logos or prices; GST is "prepare, validate, export", never "file"; anything not built yet is marked planned.
 */
export const site = {
  name: "Marunthagam",
  /** The name in Tamil, one written letter each, so the footer can animate them without breaking a letter from its sign. */
  tamilName: ["ம", "ரு", "ந்", "த", "க", "ம்"],
  company: "Setups Works",
  companyUrl: "https://setups.works",
  tagline: "Pharmacy software, rebuilt.",
  description:
    "Billing, stock, GST and accounts for retail and wholesale pharmacies in India. Batch and expiry on every line, and counter billing that keeps going offline.",
  /** Set at build time once chosen (AGENTS.md, "Before launch"). Empty values hide what depends on them. */
  url: process.env.NEXT_PUBLIC_SITE_URL || "http://localhost:3041",
  /** The address published on the company's own website. */
  email: process.env.NEXT_PUBLIC_CONTACT_EMAIL || "info@setups.works",
  /** Registered name and address of the business (a sole proprietorship), as given by the owner. Shown on the policy pages. The Grievance Officer is not chosen yet: while empty, the complaints page says the name is still to be added. */
  legalName: process.env.NEXT_PUBLIC_LEGAL_NAME || "Setups Works",
  legalAddress: process.env.NEXT_PUBLIC_LEGAL_ADDRESS || "1009G, Govitha Reddy Street, Elavur, Gummidipoondi, Tamil Nadu 601201",
  grievanceOfficer: process.env.NEXT_PUBLIC_GRIEVANCE_OFFICER || "",
  appUrl: process.env.NEXT_PUBLIC_APP_URL || "",
};

export const cta = { label: "Join the early list", href: "/early-access/" };

export type NavLink = { label: string; href: string; note?: string };

export const mainNav: NavLink[] = [
  { label: "Retail", href: "/retail/" },
  { label: "Wholesale", href: "/wholesale/" },
  { label: "Distributor network", href: "/network/" },
  { label: "Offline", href: "/offline/" },
  { label: "Try billing", href: "/demo/" },
  { label: "Pricing", href: "/pricing/" },
];

export const footerNav: { title: string; links: NavLink[] }[] = [
  {
    title: "Product",
    links: [
      { label: "All features", href: "/features/" },
      { label: "Retail", href: "/retail/" },
      { label: "Wholesale", href: "/wholesale/" },
      { label: "Distributor network", href: "/network/" },
      { label: "Offline billing", href: "/offline/" },
      { label: "Pricing", href: "/pricing/" },
    ],
  },
  {
    title: "Explore",
    links: [
      { label: "What stands out", href: "/different/" },
      { label: "Try billing", href: "/demo/" },
      { label: "By role", href: "/roles/" },
      { label: "Security", href: "/security/" },
      { label: "Questions", href: "/faq/" },
      { label: "Pharmacy terms", href: "/glossary/" },
    ],
  },
  { title: "Everyday ease", links: [...ease, ...extras].map(({ label, href }) => ({ label, href })) },
  {
    title: "Company",
    links: [
      { label: "About", href: "/about/" },
      { label: "Early access", href: "/early-access/" },
      { label: "Contact", href: "/contact/" },
      { label: "Legal", href: "/legal/" },
    ],
  },
];
