import Link from "next/link";
import { ArrowIcon } from "@/components/ArrowIcon";

export default function NotFound() {
  return (
    <section className="phero nf">
      <div className="wrap">
        <div className="nf__code sun-text fade-up">404</div>
        <h1 className="h2 fade-up" style={{ ["--d" as string]: "120ms" }}>
          This shelf is empty
        </h1>
        <p className="lead fade-up" style={{ ["--d" as string]: "220ms" }}>
          The page you were looking for isn&apos;t here. It may have moved, or the link may be mistyped.
        </p>
        <div className="hero__ctas fade-up" style={{ ["--d" as string]: "320ms" }}>
          <Link href="/" className="btn btn--sun">
            <ArrowIcon size={16} />
            Back to home
          </Link>
          <Link href="/features/" className="btn btn--ghost btn--lg">
            Browse features
          </Link>
        </div>
      </div>
    </section>
  );
}
