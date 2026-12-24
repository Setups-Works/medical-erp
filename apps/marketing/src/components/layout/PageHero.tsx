import { SplitHeading } from "@/components/motion/SplitHeading";
import { cn } from "@/lib/cn";

type Props = {
  title: React.ReactNode;
  lead?: React.ReactNode;
  /** Buttons. */
  children?: React.ReactNode;
  /** The working piece of the page, full width under the title, like the home page's dashboard. */
  stage?: React.ReactNode;
  /** A drawing beside the title, both inside one large panel. */
  art?: React.ReactNode;
  /** Something to use beside the title, such as a form. */
  aside?: React.ReactNode;
};

/** Title block of an inside page, in one of three shapes: over a stage, in a panel with a drawing, or beside something to use. */
export function PageHero({ title, lead, children, stage, art, aside }: Props) {
  const heading = (className: string) => <SplitHeading as="h1" onLoad className={cn("h-page", className)}>{title}</SplitHeading>;
  const buttons = children && <div className="flex shrink-0 flex-wrap gap-3">{children}</div>;
  if (art)
    return (
      <section className="wrap pt-3 pb-14 md:pb-20">
        <div className="grid grid-cols-[minmax(0,1fr)] items-center gap-6 overflow-hidden rounded-panel bg-green-wash p-6 pt-10 sm:p-10 lg:min-h-[clamp(470px,calc(100svh-128px),660px)] lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)] lg:gap-10 lg:p-14">
          <div>
            {heading("text-[clamp(2.4rem,4.9vw,4.6rem)]!")}
            {lead && <p className="lead mt-5 max-w-[46ch]">{lead}</p>}
            {buttons && <div className="mt-8">{buttons}</div>}
          </div>
          {art}
        </div>
      </section>
    );
  if (aside)
    return (
      <section className="wrap grid grid-cols-[minmax(0,1fr)] items-center gap-10 pt-8 pb-16 md:pt-12 md:pb-24 lg:grid-cols-2 lg:gap-[5vw]">
        <div>
          {heading("text-[clamp(2.5rem,5.2vw,4.9rem)]!")}
          {lead && <p className="lead mt-6 max-w-[50ch]">{lead}</p>}
          {buttons && <div className="mt-8">{buttons}</div>}
        </div>
        {aside}
      </section>
    );
  return (
    <section className={cn("wrap pt-8 md:pt-12", stage ? "pb-14 md:pb-20" : "pb-9 md:pb-12")}>
      {heading("max-w-[19ch] lg:max-w-none")}
      {(lead || buttons) && (
        <div className="mt-5 flex flex-col justify-between gap-6 lg:flex-row lg:items-end">
          {lead && <p className="lead max-w-[60ch]">{lead}</p>}
          {buttons}
        </div>
      )}
      {stage && <div className="mt-8 md:mt-10">{stage}</div>}
    </section>
  );
}
