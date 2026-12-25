/** The wholesale screens take the same document look as sales and purchase (`.ledger`, packages/ui theme.css). */
export default function WholesaleLayout({ children }: { children: React.ReactNode }) {
  return <div className="ledger contents">{children}</div>;
}
