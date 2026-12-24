import type { IconName } from "@/components/ui/Icon";
import { site } from "./site";

/*
 * Every policy of the site, checked against the laws listed in LEGAL_SOURCES.md; no lawyer has reviewed them. Say only what is true today: no response times,
 * refund periods, hosting places or officers' names that nobody has decided. Facts: docs/security/SECURITY.md, docs/compliance/COMPLIANCE.md
 * (DPDP rows) and RESEARCHED_ANSWERS.md R-09, R-23, R-52.
 */
export type LegalSection = { h: string; p?: string[]; list?: string[] };
export type Policy = { slug: string; href: string; title: string; note: string; icon: IconName; short: string[]; sections: LegalSection[] };
const reach = site.email || site.companyUrl.replace("https://", "");
const { name, company } = site;
const at = site.legalAddress || "India";
const officer = site.grievanceOfficer ? `${site.grievanceOfficer}, Grievance Officer` : "The Grievance Officer";

export const policies: Policy[] = [
  {
    slug: "privacy", href: "/privacy/", title: "Privacy", note: "What we know about you, and why", icon: "eye",
    short: ["No accounts, ads or tracking on this site", "Your message reaches us only if you send it", "A pharmacy’s records belong to the pharmacy"],
    sections: [
      { h: "Who runs this", p: [`${site.legalName || company} makes ${name} and this website. It is a sole proprietorship in India.`, `Address: ${at}.`] },
      { h: "Browsing", p: ["You can read every page and use every demo without telling us who you are. We run no advertising or analytics. What you type into a demo stays in your browser and disappears when you leave.", "The company that hosts these pages may keep ordinary access logs, such as an IP address and the page asked for, to keep the site running and safe."] },
      { h: "What we collect", list: ["What you write in a message to us: name, business, city, mobile number and your question", "Nothing else that you type on this site"], p: ["We don’t ask for passwords, payment details or health information here. Please don’t send them."] },
      { h: "Writing to us", p: ["Our forms turn your answers into a message on your own device. We only see it if you send it. We then use your name, business, city and phone number to reply, and for nothing else. Never include a patient’s details."] },
      { h: "Records in the software", p: [`When a pharmacy uses ${name}, the bills, customers and prescriptions in it belong to that pharmacy. It decides what to record and who may see it. We handle those records only to provide the software. The data processing page says how.`] },
      { h: "Who we share with", p: ["We don’t sell personal data. We pass it on only when a service we use needs it to do its job for us, or when the law obliges us to."] },
      { h: "How we protect it", p: ["The site is served over an encrypted connection and keeps no database of visitors. Only the people who answer you may read your message."] },
      { h: "How long we keep it", p: ["Your message is kept while we’re in touch about it. Ask us to delete it and we will, unless a law says we must keep it."] },
      { h: "Children", p: ["This site is for businesses and isn’t meant for anyone under 18."] },
      { h: "What you can ask for", list: ["A copy of what we hold about you", "A correction", "Deletion", "To withdraw a permission you gave, as easily as you gave it", "Someone to act for you if you die or can’t act yourself"], p: ["These rights come from the Digital Personal Data Protection Act, 2023. If your details are in a pharmacy’s records, ask that pharmacy first."] },
      { h: "Reaching us", p: [`Privacy requests: ${reach}. Not happy with the answer? See Complaints.`] },
    ],
  },
  {
    slug: "terms", href: "/terms/", title: "Terms", note: "Using this website", icon: "file",
    short: ["These terms cover the website only", "The software has its own agreement", "A planned feature can’t be used yet"],
    sections: [
      { h: "Scope", p: [`This page is about the website. A pharmacy that uses ${name} accepts a separate agreement with ${company}.`] },
      { h: "What you read here", p: ["The product is still changing, and so will these pages. A feature marked planned can’t be used yet. If this site ever disagrees with a signed agreement, follow the agreement."] },
      { h: "The demos", p: ["They are illustrations. The shops, brands, amounts and prescriptions in them are made up, and a practice bill has no legal value."] },
      { h: "Joining the early list", p: ["It costs nothing and binds nobody. It isn’t an order, and it doesn’t promise a date or a price."] },
      { h: "Our work", p: [`The name ${name}, the design and the words on this site belong to ${company}. Quote or link to them freely. Please don’t copy the site or pass it off as yours.`] },
      { h: "Using the site fairly", p: ["Look around as much as you like. Please don’t attack the site, overload it, or use it to pass on someone else’s private information."] },
      { h: "How far you can rely on it", p: ["We take care to keep these pages right, but they can contain mistakes and the site may be unavailable at times. Don’t base a purchase, a tax return or a sale of medicine on this site alone. Nothing here takes away a right the law gives you."] },
      { h: "Law", p: ["Indian law applies to these terms."] },
      { h: "Reaching us", p: [`Anything about these terms: ${reach}.`] },
    ],
  },
  {
    slug: "disclaimer", href: "/legal/disclaimer/", title: "Disclaimer", note: "What this site is not", icon: "shield",
    short: ["Not medical, legal or tax advice", "The pharmacist decides, and you file your returns", "Names and figures in the demos are invented"],
    sections: [
      { h: "Medicines", p: ["Nothing here is medical advice, and nothing here tells a patient what to take. Finding the same salt under another brand is information for the pharmacy. Whether it may be dispensed is for the registered pharmacist and, where the law says so, the doctor."] },
      { h: "Schedules and registers", p: [`${name} helps a pharmacy ask the right questions and keep its registers. It doesn’t replace a licence, a pharmacist or the pharmacy’s own legal duties. Rules change and can differ by state, so check the current one.`] },
      { h: "GST and accounts", p: [`${name} prepares and checks figures and gives you files to export. It doesn’t file returns. You or your accountant review and file them, and are responsible for them.`] },
      { h: "The AI assistant", p: ["An AI writes its sentences and can get them wrong. The table under an answer comes from your records, so check it before you act. It gives no medical or tax advice."] },
      { h: "The medicine list", p: ["A ready list saves typing. It is searched online, and it can be incomplete or out of date. It doesn’t say that a medicine is approved, in stock or priced as shown. Check the pack for the salt, strength, MRP and expiry, and confirm tax and schedule yourself."] },
      { h: "Invented examples", p: ["Shops, distributors, people, most brands, prices and stock on this site are made up. Any likeness to a real business is an accident."] },
      { h: "Other companies’ names", p: ["Marg ERP, Tally, TallyPrime, BUSY, Vyapar, GoFrugal, Zoho Books, WhatsApp, Microsoft Entra ID, Google Workspace and other product names are trademarks of their owners.", "We use them only as words, and only to say whose files or services ours can work with. We show no logos and make no comparison. None of these companies sponsors, endorses or has checked this product, and we aren’t their partner or reseller.", `If you own one of these names and something here looks wrong, write to ${reach} and we’ll put it right.`] },
      { h: "Links", p: ["Some pages link to other sites. We don’t control what is on them."] },
    ],
  },
  {
    slug: "cookies", href: "/legal/cookies/", title: "Cookies", note: "There are none to accept here", icon: "lock",
    short: ["This website sets no cookies", "So there is no banner to click away", "The software uses only what sign-in needs"],
    sections: [
      { h: "On this website", p: ["We set no cookies and save nothing in your browser’s storage. Fonts and pictures come from this site, not from an advertising or tracking company."] },
      { h: "In the software", p: [`When a pharmacy signs in to ${name}, a cookie keeps that person signed in and protects the session. Without it nobody could work. The counter app also keeps its own encrypted copy of what it needs to bill offline.`] },
      { h: "If this changes", p: ["Should we ever want to measure visits with something that needs your permission, we’ll ask first and this page will say so."] },
    ],
  },
  {
    slug: "data-processing", href: "/legal/data-processing/", title: "Data processing", note: "For pharmacies that use the software", icon: "key",
    short: ["You decide what is recorded, we process it for you", "Each business is kept apart in the database", "If something goes wrong, you’re told without delay"],
    sections: [
      { h: "Who does what", p: ["Under the Digital Personal Data Protection Act, 2023, your pharmacy decides why customer and patient details are kept. It is the data fiduciary. We are its data processor and act on its instructions, under a written agreement."] },
      { h: "What may be in your records", list: ["Customers: name, phone, address, purchases, dues", "Patients and doctors: prescription details the law asks for", "Staff: name, role, sign-ins and what they did", "Suppliers: contacts, licences, GSTIN, bank details"] },
      { h: "How it is protected", list: ["Each business’s rows are separated in the database itself", "Encrypted on the way to us, and prescription images encrypted in storage", "Every person sees only what their role allows", "Changes are written to a log that shows tampering", "The offline copy on a counter computer is encrypted"] },
      { h: "Other companies involved", p: ["Some work needs another company: hosting, medicine data, and, if you turn them on, WhatsApp, SMS, email and the AI provider. The list, with names, comes with your agreement. The AI assistant is off until the owner reads a notice and accepts. Patient, prescription and contact details are never sent to it."] },
      { h: "Asking your customers", p: ["A bill can be sent to a number a customer gives you for it. Offers and reminders need their permission first. The software records that permission and stops when it’s withdrawn."] },
      { h: "How long records stay", p: ["Tax and drug laws make a pharmacy keep some records for years. GST books, for example, are kept for 72 months after the due date of that year’s annual return. A customer’s request for deletion can’t override that. Other personal details can go when they’re no longer needed."] },
      { h: "If there is a breach", p: ["We tell the pharmacies affected without delay, with what we know, so they can inform their customers and the Data Protection Board."] },
      { h: "When you leave", p: ["Your records are yours to take. How they’re handed over and deleted is written in your agreement."] },
    ],
  },
  {
    slug: "refunds", href: "/legal/refunds/", title: "Refunds and cancellation", note: "Nothing is sold here yet", icon: "move",
    short: ["We take no payment on this site", "Joining the early list is free", "Refund terms are shown before you ever pay"],
    sections: [
      { h: "Today", p: ["There is no price, no checkout and no subscription on this website, so there is nothing to refund. If anyone asks you to pay for a place on the early list, it isn’t us. Please tell us."] },
      { h: "Leaving the early list", p: [`Write to us and we’ll take you off it: ${reach}.`] },
      { h: "When plans are on sale", p: ["Before the first payment you’ll see these in writing:"], list: ["The full price, with GST shown separately", "What period it covers and whether it renews", "How to cancel, and what happens to your records", "When money comes back, and how"] },
      { h: "What we already promise", list: ["No box is ticked for you. You buy only by saying yes", "No cancellation fee that we wouldn’t pay ourselves", "If the software is defective or isn’t what we described, we won’t refuse to put it right or refund it", "An accepted refund is paid within a reasonable time, as the rules require"] },
      { h: "Medicines", p: ["We sell software, not medicines. For a return or refund on something from a pharmacy, ask that pharmacy."] },
    ],
  },
  {
    slug: "acceptable-use", href: "/legal/acceptable-use/", title: "Acceptable use", note: "What the software isn’t for", icon: "users",
    short: ["For licensed, lawful trade", "Messages only to people who agreed", "Keys and passwords stay with their owner"],
    sections: [
      { h: "Lawful trade only", p: [`Use ${name} for a business that holds the licences its trade needs. Don’t use it to sell what you may not sell, or to make false bills, batches, prescriptions or registers.`] },
      { h: "Other people’s details", p: ["Record what you need and no more. Don’t look up a customer out of curiosity, and don’t put patient details in notes, messages or support requests where they don’t belong."] },
      { h: "Messages", p: ["Send offers and reminders only to people who agreed, and stop when they ask. WhatsApp and SMS have rules of their own, and they apply to you too."] },
      { h: "Accounts, keys and the API", list: ["One sign-in for each person", "Give an API key only what its program needs", "Revoke a key you no longer use", "Don’t try to reach another business’s data", "Don’t get around limits or overload the service"] },
      { h: "If this is broken", p: ["We may pause the account or key that causes harm. Where we can, we’ll talk to you first."] },
    ],
  },
  {
    slug: "security-reports", href: "/legal/security-reports/", title: "Reporting a security problem", note: "Found a hole? Tell us first", icon: "bell",
    short: ["Tell us privately, before anyone else", "Never open someone else’s records to prove it", "Honest reports are welcome"],
    sections: [
      { h: "How to tell us", p: [`Write to ${reach}. Say where the problem is, the steps to see it, and what someone could do with it.`] },
      { h: "Please do", list: ["Use only accounts and data that are yours", "Stop as soon as you’ve seen the problem", "Give us a fair chance to fix it before you write about it"] },
      { h: "Please don’t", list: ["Look at, change or copy another business’s records", "Flood or slow down the service", "Trick our staff or our customers"] },
      { h: "What we’ll do", p: ["We’ll read it, tell you whether we can see the same thing, and let you know when it’s fixed. If you kept to this page, we won’t treat your report as an attack. We don’t pay rewards at the moment."] },
    ],
  },
  {
    slug: "accessibility", href: "/legal/accessibility/", title: "Accessibility", note: "Made to be used by everyone", icon: "keyboard",
    short: ["Works with a keyboard alone", "Animations stop if your device asks", "Not yet checked by an outside expert"],
    sections: [
      { h: "What we aim for", p: ["The Web Content Accessibility Guidelines (WCAG) 2.2, level AA. We check our own work against them. No outside expert has audited the site yet, so we don’t claim that it meets them everywhere."] },
      { h: "What works today", list: ["Every link, button and demo can be used with a keyboard", "If your device asks for less motion, things appear without moving", "Text can be enlarged in your browser", "Results in the demos are announced to screen readers"] },
      { h: "What is weaker", p: ["On a phone the large sample dashboards are shown as a small picture of the whole screen. The words around them say what matters."] },
      { h: "Something in your way?", p: [`Tell us the page and what you use to read it: ${reach}.`] },
    ],
  },
  {
    slug: "complaints", href: "/legal/complaints/", title: "Complaints", note: "When something isn’t right", icon: "chat",
    short: ["Write to us first", "Settled within one month", "There is always a next step after us"],
    sections: [
      { h: "Tell us", p: [`${officer} at ${company}: ${reach}. Say what happened, when, and what would put it right.`, ...(site.grievanceOfficer ? [] : ["The officer’s name is still to be added here."]), `By post: ${site.legalName || company}, ${at}.`] },
      { h: "How long it takes", p: ["We settle a complaint as soon as we can, and within one month of receiving it. Once the software is on sale, we’ll also confirm within 48 hours that a customer’s complaint has arrived."] },
      { h: "If you’re still not satisfied", p: ["About personal data, you can go to the Data Protection Board of India once its complaint process applies, and to the authorities under the Information Technology Act, 2000 until then. As a consumer, you can also call the National Consumer Helpline on 1915."] },
      { h: "A complaint about a pharmacy", p: ["Speak to the pharmacy first. It sells the medicine and decides what it records about you. For the quality of a medicine or how it was sold, contact your state’s drugs control department."] },
    ],
  },
];

export const policy = (slug: string) => policies.find((p) => p.slug === slug)!;

/** Questions on the hub, each answered in a line or two by the page it links to. */
export const legalQuestions: { q: string; a: string; slug: string }[] = [
  { q: "Do you track me?", a: "No. There are no cookies, ads or analytics on this site.", slug: "cookies" },
  { q: "Whose records are they?", a: "The pharmacy’s. We only process them so the software works.", slug: "data-processing" },
  { q: "Do you file my GST?", a: "No. We prepare and check the figures. You or your accountant file them.", slug: "disclaimer" },
  { q: "Can the AI be wrong?", a: "Yes. That’s why every answer comes with the table it was read from.", slug: "disclaimer" },
];

/** One-line notes placed under a section that could be mistaken for advice, a promise or a partnership. */
export const notes = {
  medicine: "Information for the pharmacy, not medical advice. Whether another brand may be dispensed is for the registered pharmacist and, where the law says so, the doctor.",
  schedule: "A simplified example. Rules change and can differ by state. The pharmacist remains responsible for every sale.",
  gst: "Prepares and checks figures, and doesn’t file returns. You or your accountant review and file them.",
  accounts: "Not tax or accounting advice. Your accountant decides how an entry is treated.",
  ai: "An AI writes the sentences and can get them wrong. Check the table before you act on an answer.",
  makers: "Product names are trademarks of their owners, who don’t endorse us. Headings are examples and may differ in your version.",
  partners: "Names are trademarks of their owners, who don’t endorse us. Some of these need your own account with that company, at its price.",
  offers: "Distributors, prices and stock shown here are invented.",
  list: "The list saves typing. Check salt, strength and MRP against the pack, and confirm tax and schedule yourself.",
  price: "This is what each edition is planned to include. The final plans may differ.",
} as const;
