/** Numbered vertical steps; the gold line draws itself and each dot lights up in turn when it scrolls in. */
export function Timeline({ steps }: { steps: { t: string; d: string }[] }) {
  return (
    <ol className="tl reveal">
      {steps.map((s, i) => (
        <li key={s.t}>
          <span className="tl__n" style={{ ["--i" as string]: i }}>
            {i + 1}
          </span>
          <div>
            <h3>{s.t}</h3>
            <p className="body">{s.d}</p>
          </div>
        </li>
      ))}
    </ol>
  );
}
