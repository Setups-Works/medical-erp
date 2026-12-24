import { site } from "./site";

export const NETWORK_FAQ = "Ordering from distributors";

export const faqs: { group: string; items: { q: string; a: string }[] }[] = [
  {
    group: "The basics",
    items: [
      { q: `What is ${site.name}?`, a: `Software to run a pharmacy: billing, stock, purchases, GST, accounts and reports. There are two editions, Retail for medical shops and Wholesale for distributors, and a business can use both.` },
      { q: "Can I use it today?", a: "Not as a general release yet. We are finishing and testing it, and inviting pharmacies from the early list first." },
      { q: "What does it cost?", a: "Prices aren’t decided yet. People on the early list will hear them first." },
      { q: "Can I use it on my phone?", a: "Yes, in the browser, for everything except the billing counter. Separate apps for owners and salesmen are planned." },
    ],
  },
  {
    group: "At the counter",
    items: [
      { q: "What happens when the internet goes?", a: "The desktop app carries on with walk-in bills paid by cash, UPI or card. Prescription medicines, credit sales and returns wait until you’re back, because the server has to check them." },
      { q: "Which printers and scanners work?", a: "Thermal printers (2 and 3 inch), A4 and A5 printers, and USB barcode scanners that behave like a keyboard." },
      { q: "Do my staff need to know computers well?", a: "If they can type a medicine’s name, they can bill. Practice mode lets them learn on sample data first." },
    ],
  },
  {
    group: NETWORK_FAQ,
    items: [
      { q: "How do I link with my distributor?", a: "They make a code on their side and give it to you. Enter it under Distributor orders and say which of your suppliers it is. The code works once and lapses after 7 days." },
      { q: "Do I see every distributor’s stock live?", a: "Live figures come from distributors who also use Marunthagam and have linked with you. For the rest you load the price list they send, and its date is shown beside the offer. A distributor can also choose to show only “in stock” instead of the number." },
      { q: "How is the best offer chosen?", a: "By what each strip you receive really costs, after the discount and with free strips counted, for the quantity you want. A distributor who is short of stock goes to the bottom. You can always pick another." },
      { q: "What if I buy from three distributors at once?", a: "Fill one basket. It becomes one purchase order for each distributor. Linked ones receive theirs straight away; the others are ready for you to send." },
      { q: "Can it connect to my distributor’s own software?", a: "Not directly today. If they don’t use Marunthagam, their price list or an agreed rate is how they join the comparison." },
    ],
  },
  {
    group: "The AI assistant",
    items: [
      { q: "What can I ask it?", a: "About your sales, stock, expiry, reorder levels, the price of a bill, and documents you upload. It answers with a table from your own records." },
      { q: "Can it change my bills or stock?", a: "No. It has no way to save, edit, cancel or send anything. Ask it to and it tells you which screen to use." },
      { q: "Is my data sent to an AI company?", a: "The question and the few figures needed for the answer are, after phone numbers, emails and ID numbers are removed. Customers, patients, prescriptions, GSTINs and bank details are never sent. It is off until the owner reads the notice and switches it on." },
    ],
  },
  {
    group: "Rules and tax",
    items: [
      { q: "Who files the GST return?", a: "You do, or your CA. The software gets the figures ready, points out what’s missing and gives you the file to upload." },
      { q: "What about prescription medicines?", a: "The bill won’t go through until the doctor and prescription are filled in. For Schedule H1, those same details become the register. Whether to dispense is always the pharmacist’s call." },
      { q: "What happens when a GST rate changes?", a: "The new rate is entered with its start date. Bills before that date keep the old rate and bills after it use the new one." },
    ],
  },
  {
    group: "Your data",
    items: [
      { q: "I already use other software. Is switching painful?", a: "It’s mostly checking, not typing. Export your medicines, customers, suppliers and stock to Excel or CSV, and they are matched, checked and shown to you. Nothing is saved until you approve it. We can’t open another program’s own data files, and old bills stay where they are." },
      { q: "Can my developer connect our own program?", a: "Yes. Make a key, choose what it may do, and it can read stock, bills and customers or place orders. A practice copy of your business is there to test on." },
      { q: "Can another pharmacy see my data?", a: "No. Each business is separated in the database itself, not only on the screen." },
      { q: "Can I take my data out?", a: "Yes. You can export the data your business owns." },
    ],
  },
];
