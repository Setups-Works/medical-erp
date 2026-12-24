import type { Metadata } from "next";
import { ContactForm } from "@/components/ContactForm";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";
import { contactEmail } from "@/content/site";

export const metadata: Metadata = {
  title: "Contact & demo",
  description: "Book a Marunthagam demo or ask the team a question.",
};

const next = [
  { t: "We get back to you", d: "To set a time that suits your shop's quiet hours." },
  { t: "A short walkthrough", d: "Counter billing, purchase entry, stock and GST — on screen, with sample data." },
  { t: "Your questions, answered honestly", d: "Including what's live today and what's coming later." },
];

export default function ContactPage() {
  return (
    <>
      <PageHero
        eyebrow="Contact"
        title={[{ text: "Book a demo, " }, { text: "or just ask", sun: true }]}
        lead="Tell us a little about your pharmacy and we'll show you Marunthagam with the things you care about first."
        primary={null}
      />

      <section className="sec" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap split">
          <div className="reveal reveal--left">
            <Eyebrow>What happens next</Eyebrow>
            <ol className="tl reveal" style={{ marginTop: 28 }}>
              {next.map((s, i) => (
                <li key={s.t}>
                  <span className="tl__n" style={{ ["--i" as string]: i }}>
                    {i + 1}
                  </span>
                  <div>
                    <h3>{s.t}</h3>
                    <p className="body">{s.d}</p>
                  </div>
                </li>
              ))}
            </ol>
            <div className="card" style={{ padding: 20, marginTop: 32 }}>
              <div className="micro">Prefer email?</div>
              <a href={`mailto:${contactEmail}`} style={{ display: "inline-block", marginTop: 6, fontSize: 18 }} className="link-arrow">
                {contactEmail}
              </a>
            </div>
          </div>
          <div className="reveal reveal--right" id="demo">
            <ContactForm purpose="demo" />
          </div>
        </div>
      </section>
    </>
  );
}
