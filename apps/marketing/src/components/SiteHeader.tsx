"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { links, mainNav, productMenu, resourcesMenu, utilityNav } from "@/content/site";
import { ArrowIcon } from "./ArrowIcon";
import { BrandMark } from "./BrandMark";

function isActive(pathname: string, href: string) {
  if (href === "/") return pathname === "/";
  return pathname.startsWith(href.replace(/\/$/, ""));
}

function Dropdown({
  label,
  items,
  active,
  wide = false,
}: {
  label: string;
  items: { label: string; href: string; d: string }[];
  active: boolean;
  wide?: boolean;
}) {
  return (
    <div className="mega">
      <button type="button" className="mega__btn" aria-haspopup="true" style={active ? { fontWeight: 600 } : undefined}>
        {label}
        <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" aria-hidden="true">
          <path d="M6 9l6 6 6-6" />
        </svg>
      </button>
      <div className={wide ? "card mega__panel" : "card mega__panel mega__panel--narrow"}>
        {items.map((p, i) => (
          <Link key={p.href} href={p.href} className={wide && i === 0 ? "mega__item mega__item--wide" : "mega__item"}>
            <b>{p.label}</b>
            <span>{p.d}</span>
          </Link>
        ))}
      </div>
    </div>
  );
}

/** Utility bar, sticky nav with the Product mega-menu, and the pilot strip. */
export function SiteHeader() {
  const pathname = usePathname() ?? "/";
  const [scrolled, setScrolled] = useState(false);
  const menuRef = useRef<HTMLDetailsElement>(null);

  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 8);
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);

  // Close the mobile menu after navigating.
  useEffect(() => {
    if (menuRef.current) menuRef.current.open = false;
  }, [pathname]);

  const productActive = productMenu.some((p) => isActive(pathname, p.href));

  return (
    <>
      <div className="utility">
        <div className="wrap utility__in">
          <div className="utility__links">
            {utilityNav.map((n) => (
              <Link key={n.href} href={n.href} aria-current={isActive(pathname, n.href) ? "page" : undefined}>
                {n.label}
              </Link>
            ))}
          </div>
          <a href={links.signIn}>Sign in</a>
        </div>
      </div>

      <header className={scrolled ? "header is-scrolled" : "header"}>
        <div className="wrap header__in">
          <div className="header__left">
            <Link href="/" className="brand" aria-label="Marunthagam home">
              <BrandMark />
              Marunthagam
            </Link>
            <nav className="header__nav" aria-label="Main">
              <Dropdown label="Product" items={productMenu} active={productActive} wide />
              <Dropdown label="Resources" items={resourcesMenu} active={resourcesMenu.some((r) => isActive(pathname, r.href))} />
              {mainNav.map((n) => (
                <Link key={n.href} href={n.href} aria-current={isActive(pathname, n.href) ? "page" : undefined}>
                  {n.label}
                </Link>
              ))}
            </nav>
          </div>
          <div className="header__ctas">
            <Link href={links.pilot} className="btn btn--ghost">
              Join the pilot
            </Link>
            <Link href={links.demo} className="btn btn--dark">
              <ArrowIcon />
              Book a demo
            </Link>
            <details className="menu" ref={menuRef}>
              <summary aria-label="Open menu">
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true">
                  <path d="M4 7h16M4 12h16M4 17h16" />
                </svg>
              </summary>
              <div className="card menu__panel">
                <div className="micro menu__label">Product</div>
                {productMenu.map((p) => (
                  <Link key={p.href} href={p.href}>
                    {p.label}
                  </Link>
                ))}
                <div className="micro menu__label">Company</div>
                {[...mainNav, ...resourcesMenu].map((n) => (
                  <Link key={n.href} href={n.href}>
                    {n.label}
                  </Link>
                ))}
                <a href={links.signIn}>Sign in</a>
                <Link href={links.demo} className="btn btn--dark" style={{ marginTop: 6 }}>
                  <ArrowIcon />
                  Book a demo
                </Link>
              </div>
            </details>
          </div>
        </div>
      </header>

      <div className="promo">
        <div className="promo__in">
          <span className="promo__badge">PILOT 2026</span>
          <span className="promo__copy">Now onboarding our first retail pharmacies and distributors in India.</span>
          <span className="promo__hot">Limited seats</span>
          <Link href="/pilot/">→ See what pilots get</Link>
        </div>
      </div>
    </>
  );
}
