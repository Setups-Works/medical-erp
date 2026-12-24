/** The purchase screens take the document look of the dashboard mockup (`.ledger`, packages/ui theme.css). */
export default function PurchaseLayout({ children }: { children: React.ReactNode }) {
  return <div className="ledger contents">{children}</div>;
}
