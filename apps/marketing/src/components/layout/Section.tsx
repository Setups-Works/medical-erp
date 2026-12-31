import { SplitHeading } from "@/components/motion/SplitHeading";
import { Note } from "@/components/ui/Note";
import type { notes } from "@/content/legal";
import { cn } from "@/lib/cn";

/** A titled block of a page. `tone` runs a colour from edge to edge behind it; `action` sits across from the title, `note` is a disclaimer under it. */
export function Section({ title, text, children, className, id, tone, action, note }: { title: string; text?: string; children: React.ReactNode; className?: string; id?: string; tone?: "soft" | "wash"; action?: React.ReactNode; note?: keyof typeof notes }) {
  return (
    <section id={id} className={cn("py-14 md:py-20", tone === "soft" && "bg-soft", tone === "wash" && "bg-green-wash", className)}>
      <div className="wrap">
        <div className="mb-7 flex flex-col justify-between gap-5 md:mb-9 lg:flex-row lg:items-end">
          <div>
            <SplitHeading className="h-section max-w-[24ch] lg:max-w-[28ch]">{title}</SplitHeading>
            {text && <p className="lead mt-3 max-w-[60ch]">{text}</p>}
          </div>
          {action && <div className="shrink-0">{action}</div>}
        </div>
        {children}
        {note && <Note of={note} />}
      </div>
    </section>
  );
}
