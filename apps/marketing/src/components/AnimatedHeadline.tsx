/**
 * Display headline (design.md §3: light 300 weight, negative tracking) with the key phrase in the sun gradient.
 * Loads in with the spec's fade + 12px rise.
 */
export function AnimatedHeadline({
  parts,
  as: Tag = "h1",
  className = "h1",
  delay = 60,
}: {
  parts: { text: string; sun?: boolean }[];
  as?: "h1" | "h2";
  className?: string;
  delay?: number;
}) {
  return (
    <Tag className={`${className} fade-up`} style={{ ["--d" as string]: `${delay}ms` }}>
      {parts.map((p, i) =>
        p.sun ? (
          <span key={i} className="sun-text">
            {p.text}
          </span>
        ) : (
          <span key={i}>{p.text}</span>
        ),
      )}
    </Tag>
  );
}
