"use client";

import Link from "next/link";
import { useState } from "react";
import { links } from "@/content/site";
import { ArrowIcon } from "./ArrowIcon";
import { Eyebrow } from "./Eyebrow";

/*
 * The reference's accordion gallery: one panel open, the rest as narrow rotated tabs that expand on click.
 * We have no customer quotes yet, so each panel is the pilot offer for one kind of business; add real quotes
 * only with the pharmacy's written permission (LANDING_PAGE.md §4).
 */
const panels = [
  {
    tab: "Medical shop",
    tag: "MEDICAL SHOP",
    lead: "Fast counters, the right batch every time, and an",
    hot: "H1 register that fills itself",
    tail: ". We set it up on your PCs with your own stock imported.",
    perks: ["Your items and opening stock imported", "Counters, printers and scanners set up", "Billing staff trained on the shortcuts", "Early-access pricing when plans launch"],
  },
  {
    tab: "Pharmacy chain",
    tag: "PHARMACY CHAIN",
    lead: "Every branch on one system:",
    hot: "branch-wise stock, transfers and one view of the day",
    tail: ", without a different PC setup in each shop.",
    perks: ["Branches and users set up with permissions", "Stock transfers between branches", "Owner view of sales, cash and dues", "A direct line to the team building it"],
  },
  {
    tab: "Distributor",
    tag: "DISTRIBUTOR",
    lead: "Orders, price lists and schemes with",
    hot: "credit checked before anything ships",
    tail: ", plus e-invoice and e-way bill on the same system as your accounts.",
    perks: ["Retailers, price lists and schemes imported", "Credit limits and outstanding brought across", "Order desk trained on the flow", "Early-access pricing when plans launch"],
  },
];

export function PilotCard() {
  const [open, setOpen] = useState(0);

  return (
    <section className="sec center" id="pilot">
      <div className="wrap">
        <Eyebrow>Pilot program</Eyebrow>
        <h2 className="h2">Be one of the first pharmacies on Marunthagam</h2>
        <div className="gallery reveal">
          {panels.map((p, i) => {
            const isOpen = i === open;
            return (
              <div
                key={p.tab}
                className={isOpen ? "gpanel is-open" : "gpanel"}
                onClick={() => setOpen(i)}
                role="region"
                aria-label={p.tab}
              >
                <button
                  type="button"
                  className="gpanel__tab"
                  aria-expanded={isOpen}
                  aria-controls={`pilot-${i}`}
                  tabIndex={isOpen ? -1 : 0}
                  onClick={() => setOpen(i)}
                  style={{ border: 0, background: "none", font: "inherit", color: "inherit", cursor: "pointer" }}
                >
                  <span>{p.tab}</span>
                </button>
                <div className="gpanel__body" id={`pilot-${i}`} aria-hidden={!isOpen}>
                  <span className="gallery__tag">{p.tag}</span>
                  <p className="gallery__quote">
                    {p.lead} <b>{p.hot}</b>
                    {p.tail}
                  </p>
                  <ul className="gallery__list plain">
                    {p.perks.map((x, xi) => (
                      <li key={x} style={{ ["--i" as string]: xi }}>
                        {x}
                      </li>
                    ))}
                  </ul>
                  <Link href={links.pilot} className="btn btn--sun" style={{ alignSelf: "flex-start" }} tabIndex={isOpen ? 0 : -1}>
                    <ArrowIcon size={16} />
                    Apply for the pilot
                  </Link>
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </section>
  );
}
