/** Uppercase section label with the two-square mark. */
export function Eyebrow({ children }: { children: React.ReactNode }) {
  return (
    <div className="eb">
      <span className="eb__mark" aria-hidden="true" />
      {children}
    </div>
  );
}
