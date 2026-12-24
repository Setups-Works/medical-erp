/** Marunthagam mark: an ink tile with a warm plus. Decorative unless a label is given. */
export function BrandMark({ size = 26, label }: { size?: number; label?: string }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 26 26"
      role={label ? "img" : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
    >
      <rect x="1" y="1" width="24" height="24" rx="7" style={{ fill: "var(--ink)" }} />
      <path d="M13 7.5v11M7.5 13h11" strokeWidth="3.2" strokeLinecap="round" style={{ stroke: "var(--sun-1)" }} />
    </svg>
  );
}
