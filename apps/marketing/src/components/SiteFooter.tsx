import Link from "next/link";
import { footer } from "@/content/site";
import { BrandMark } from "./BrandMark";

export function SiteFooter() {
  return (
    <footer className="footer">
      <div className="wrap footer__cols">
        <div className="footer__brand">
          <Link href="/" className="brand" style={{ fontSize: 20 }}>
            <BrandMark size={22} />
            Marunthagam
          </Link>
          <p className="body" style={{ maxWidth: 280, marginTop: 12 }}>
            Pharmacy management, simplified. Retail and wholesale on one platform, built in India by Setups Works.
          </p>
        </div>
        {footer.map((col) => (
          <div className="footer__col" key={col.h}>
            <h4>{col.h}</h4>
            {col.links.map((l) => (
              <Link key={l.l} href={l.href}>
                {l.l}
              </Link>
            ))}
          </div>
        ))}
      </div>
      <div className="footer__legal">
        <div className="wrap footer__legal-in">
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
            <span className="badge">Made for Indian GST</span>
            <span className="badge">Tenant-isolated data</span>
            <span className="badge">Every change audited</span>
          </div>
          <div style={{ display: "flex", gap: 24, color: "var(--muted)", fontSize: 14, flexWrap: "wrap" }}>
            <span>© {new Date().getFullYear()} Setups Works</span>
            <Link href="/privacy/">Privacy policy</Link>
            <Link href="/terms/">Terms</Link>
          </div>
        </div>
      </div>
    </footer>
  );
}
