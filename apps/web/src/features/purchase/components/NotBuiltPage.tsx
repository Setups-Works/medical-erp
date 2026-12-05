import { Callout, PageHeader } from "@meno/ui";

/**
 * Shared body of the purchase information pages that have nothing to show yet: what the page will do, then a plain
 * "Not built yet" callout with what it needs. No data and no controls on purpose, so nothing here can be mistaken for
 * a working screen.
 */
export function NotBuiltPage({ title, description, willDo, needs, testId }: { title: string; description: string; willDo: readonly string[]; needs: string; testId: string }) {
  return (
    <div className="flex max-w-3xl flex-col gap-4" data-testid={testId}>
      <PageHeader eyebrow="Purchase" title={title} description={description} className="mb-0" />
      <Callout tone="info" title="Not built yet">
        <span data-testid="not-built">{needs}</span>
      </Callout>
      <section aria-labelledby={`${testId}-will`} className="flex flex-col gap-2">
        <h2 id={`${testId}-will`} className="font-display text-[15px] font-semibold text-ink">
          What this page will do
        </h2>
        <ul className="list-disc pl-5 text-[13.5px] text-ink-2 marker:text-ink-4">
          {willDo.map((line) => (
            <li key={line} className="py-0.5">
              {line}
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}
