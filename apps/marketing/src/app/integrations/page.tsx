import type { Metadata } from "next";
import { Connections } from "@/components/Connections";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";

export const metadata: Metadata = {
  title: "Integrations",
  description: "Barcode scanners, printers, UPI, WhatsApp, Excel and CSV imports, GST exports, e-invoice and Tally: what Marunthagam connects to and when.",
};

const rows = [
  { n: "Barcode scanner", p: "P4", d: "Scan-first billing and item lookup." },
  { n: "Thermal and A4/A5 printing", p: "P4", d: "2\"/3\" thermal and A4/A5 invoices with templates." },
  { n: "WhatsApp and SMS bill share", p: "P4", d: "Send a bill link to the customer." },
  { n: "Distributor CSV and Excel import", p: "P3", d: "Import purchase files with item mapping that remembers your codes." },
  { n: "Import from your current software", p: "P3", d: "Items, opening stock, parties and outstanding." },
  { n: "UPI QR on screen and bill", p: "P5", d: "A QR with the amount." },
  { n: "e-Invoice and e-way bill", p: "P5", d: "For wholesale bills, through a GST provider." },
  { n: "Tally export", p: "P5", d: "Vouchers and masters for your accountant." },
  { n: "GSTR-1 and GSTR-3B export", p: "P6", d: "Prepared and validated data. You or your CA file it." },
];

export default function IntegrationsPage() {
  return (
    <>
      <PageHero
        eyebrow="Integrations"
        title={[{ text: "Plugs into the counter " }, { text: "and the books", sun: true }]}
        lead="Hardware, files and GST: the things a pharmacy already uses. Each connection arrives in the phase shown below."
        secondary={{ label: "See the roadmap", href: "/roadmap/" }}
      />
      <Connections />
      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>When each arrives</Eyebrow>
          <h2 className="h2">What connects, and in which phase</h2>
          <div className="card x-cmpwrap" style={{ marginTop: 40, textAlign: "left" }}>
            <table className="x-cmp" style={{ minWidth: 560 }}>
              <thead><tr><th scope="col">Connection</th><th scope="col">Planned phase</th><th scope="col">What it does</th></tr></thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.n}>
                    <th scope="row">{r.n}</th>
                    <td><span className="chip chip--dark">{r.p}</span></td>
                    <td style={{ textAlign: "left" }}>{r.d}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="x-note">Some connections use third-party providers (a GST provider, a WhatsApp Business provider) that may have their own costs. We will be upfront about them.</p>
        </div>
      </section>
      <CtaBand />
    </>
  );
}
