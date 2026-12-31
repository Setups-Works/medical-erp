import { Icon } from "@/components/ui/Icon";
import { Panel, PanelHead, Row, Tag, TotalBar } from "@/components/ui/Panel";
import { cn } from "@/lib/cn";

/* One strip of Cefixime 200 at ₹109.20, followed from the search box to the return. 104.00 + 2.60 + 2.60 = 109.20. */

function Check({ children }: { children: React.ReactNode }) {
  return <p className="mt-2 flex items-center gap-3 rounded-row bg-paper px-4 py-3 text-[15px]"><span className="grid size-6 shrink-0 place-items-center rounded-full bg-green text-paper"><Icon name="check" className="size-4" /></span>{children}</p>;
}

export const storySteps: { title: string; text: string; look: string; dark?: boolean; href: string; link: string; card: React.ReactNode }[] = [
  {
    title: "Find it",
    look: "bg-soft", href: "/features/catalogue/", link: "See the catalogue",
    text: "Four letters are enough. Search by brand, salt or barcode.",
    card: (
      <Panel>
        <div className="flex items-center gap-3 rounded-row bg-paper px-4 py-4 text-[20px] shadow-[inset_0_0_0_2px_var(--color-green)]">
          <Icon name="search" className="size-5 text-ink-3" /><span>cefi<span className="ml-0.5 inline-block h-5 w-0.5 translate-y-0.5 bg-green" /></span>
        </div>
        <Row a="Cefixime 200" note="Strip of 10, prescription needed" b="₹109.20" className="bg-green-wash" />
        <Row a="Cefixime 100 DT" note="Strip of 10, prescription needed" b="₹62.00" />
        <Row a="Cefixime and ofloxacin" note="Strip of 10, prescription needed" b="₹148.00" />
      </Panel>
    ),
  },
  {
    title: "Pick the batch",
    look: "bg-green-deep", dark: true, href: "/features/inventory/", link: "See inventory",
    text: "The batch that expires first is chosen. An expired one can’t be.",
    card: (
      <Panel>
        <PanelHead left="Cefixime 200" right="Three batches" />
        <Row a="CF2291" note="Expires 02/27" b={<Tag tone="green">Selected</Tag>} className="shadow-[inset_0_0_0_2px_var(--color-green)]" />
        <Row a="CF2304" note="Expires 09/27" b="44 strips" />
        <Row a={<s>CF2180</s>} note="Expired 11/26" b={<Tag tone="red">Blocked</Tag>} />
      </Panel>
    ),
  },
  {
    title: "Record the prescription",
    look: "bg-green-wash", href: "/features/compliance/", link: "See compliance",
    text: "It’s a Schedule H1 medicine, so the bill waits for the doctor and prescription.",
    card: (
      <Panel>
        <PanelHead left="Before this can be sold" right="Schedule H1" />
        <Check>Doctor and registration number</Check>
        <Check>Prescription number and image</Check>
        <Check>Patient name and address</Check>
        <TotalBar a="Schedule H1 register" b="Entry ready" tone="green" />
      </Panel>
    ),
  },
  {
    title: "Take the money",
    look: "bg-green", dark: true, href: "/demo/", link: "Try billing",
    text: "Part cash, part UPI. The two always add up to the bill.",
    card: (
      <Panel>
        <PanelHead left="Payment" right="F9" />
        <Row a="Cash" b="₹50.00" /><Row a="UPI" b="₹59.20" />
        <TotalBar a="Total, incl. GST" b="₹109.20" />
      </Panel>
    ),
  },
  {
    title: "Move the stock",
    look: "bg-amber-wash", href: "/features/inventory/", link: "See the stock ledger",
    text: "One line in the ledger. The strip that left the shelf left the system too.",
    card: (
      <Panel>
        <PanelHead left="Batch CF2291" right="Movement ledger" />
        <Row a="Purchase" note="40 bought, 4 free" b="+44" /><Row a="Earlier sales" b="−26" />
        <Row a="This bill" b="−1" className="bg-green-wash" />
        <TotalBar a="On the shelf" b="17 strips" />
      </Panel>
    ),
  },
  {
    title: "Write the books",
    look: "bg-green-deep", dark: true, href: "/features/accounting/", link: "See accounting",
    text: "The voucher posts itself, both sides equal, and the tax is ready for GSTR-1.",
    card: (
      <Panel>
        <div className={cn("grid grid-cols-[1fr_auto_auto] gap-x-6 rounded-row bg-paper px-4 py-2 text-[15px]")}>
          <span className="py-1.5 text-[14px] text-ink-3">Ledger</span><span className="py-1.5 text-right text-[14px] text-ink-3">Debit</span><span className="py-1.5 text-right text-[14px] text-ink-3">Credit</span>
          {[["Cash", "50.00", ""], ["UPI", "59.20", ""], ["Sales", "", "104.00"], ["Output CGST", "", "2.60"], ["Output SGST", "", "2.60"]].map(([a, dr, cr]) => (
            <div key={a} className="num col-span-3 grid grid-cols-subgrid border-t border-line py-1.5"><span className="font-medium">{a}</span><span className="text-right">{dr}</span><span className="text-right">{cr}</span></div>
          ))}
        </div>
        <TotalBar a="Both sides" b="₹109.20" />
      </Panel>
    ),
  },
];
