import { cn } from "@marunthagam/ui";

/**
 * Fields side by side whose boxes always line up. Label, box and message of every field share the row's own lines, so a
 * label that wraps in a narrow panel or a message under one field never pushes the box beside it out of place.
 * Children must be `Field` or `ReadOnlyField`; the columns are the caller's.
 */
export function FieldRow({ className, children, ...rest }: { className?: string; children: React.ReactNode; "data-testid"?: string }) {
  return (
    <div
      className={cn(
        "grid gap-x-4 gap-y-1.5 *:row-span-3 *:grid *:grid-cols-[minmax(0,1fr)] *:grid-rows-subgrid [&>*>:first-child]:self-end",
        className,
      )}
      {...rest}
    >
      {children}
    </div>
  );
}
