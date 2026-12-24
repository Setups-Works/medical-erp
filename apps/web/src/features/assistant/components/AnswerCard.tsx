import type { AssistantCard } from "@marunthagam/api-client";

/** A table of figures the services worked out; numbers are right-aligned and never reformatted by the words around them. */
export function AnswerCard({ card }: { card: AssistantCard }) {
  return (
    <div className="overflow-x-auto" data-testid="assistant-card">
      <table className="w-full text-[13px]">
        <caption className="pb-1 text-left text-[12.5px] font-medium text-ink">{card.title}</caption>
        <thead>
          <tr className="border-b border-line text-ink-3">{(card.columns ?? []).map((c) => <th key={c} scope="col" className="py-1 pr-3 text-left font-normal">{c}</th>)}</tr>
        </thead>
        <tbody>
          {(card.rows ?? []).map((r, i) => (
            <tr key={i} className="border-b border-line">
              {r.map((v, j) => <td key={j} className={`py-1 pr-3 text-ink ${/^-?\d+(\.\d+)?$/.test(v) ? "text-right font-mono" : ""}`}>{v}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
