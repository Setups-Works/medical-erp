import { useInView, useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";

/** Text of a demo's search box. It types itself once when it comes into view, and stops as soon as the visitor types. */
export function useTyped(text: string) {
  const ref = useRef<HTMLDivElement>(null);
  const touched = useRef(false);
  const seen = useInView(ref, { once: true, amount: 0.5 });
  const still = useReducedMotion();
  const [value, set] = useState(text);
  useEffect(() => {
    if (!seen || still || touched.current) return;
    let n = 0;
    set("");
    const id = setInterval(() => {
      if (touched.current) return clearInterval(id);
      n += 1;
      set(text.slice(0, n));
      if (n >= text.length) clearInterval(id);
    }, 170);
    return () => clearInterval(id);
  }, [seen, still, text]);
  return { ref, value, seen, type: (v: string) => { touched.current = true; set(v); } };
}
