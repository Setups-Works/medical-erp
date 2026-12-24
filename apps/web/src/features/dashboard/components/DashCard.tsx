import Link from "next/link";
import { Card } from "@marunthagam/ui";
import { cn } from "./cn";

/** A dashboard card: a small heading, a muted note beside it and one link on the right. */
export function DashCard({ title, note, href, linkLabel, aside, className, children, "data-testid": testId }: { title: string; note?: string; href?: string; linkLabel?: string; aside?: React.ReactNode; className?: string; children: React.ReactNode; "data-testid"?: string }) {
  return (
    <Card className={cn("flex min-w-0 flex-col", className)} data-testid={testId}>
      <div className="mb-4 flex flex-wrap items-baseline gap-x-2 gap-y-1">
        <h2 className="text-[13.5px] font-medium text-ink">{title}</h2>
        {note && <span className="text-[12.5px] text-ink-4">{note}</span>}
        {aside && <span className="ml-auto">{aside}</span>}
        {href && (
          <Link href={href} className={cn("text-[12.5px] text-ink-3 hover:text-ink", !aside && "ml-auto")}>
            {linkLabel}
          </Link>
        )}
      </div>
      {children}
    </Card>
  );
}
