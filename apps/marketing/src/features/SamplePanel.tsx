import { Panel, PanelHead, Row, TotalBar } from "@/components/ui/Panel";
import type { Sample } from "@/content/modules";

/** A module's sample figures in the bill frame. */
export function SamplePanel({ sample, className }: { sample: Sample; className?: string }) {
  return (
    <Panel className={className}>
      <PanelHead left={sample.head} right={sample.side} />
      {sample.rows.map((r) => <Row key={r.a} a={r.a} note={r.note} b={r.b} />)}
      <TotalBar a={sample.total.a} b={sample.total.b} />
    </Panel>
  );
}
