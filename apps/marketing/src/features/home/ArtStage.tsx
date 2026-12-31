"use client";

import { MotionConfig, motion } from "motion/react";
import { ModuleArt } from "./ModuleArt";

/** A module's drawing, playing once when it is first seen. Decorative. */
export function ArtStage({ slug }: { slug: string }) {
  return (
    <MotionConfig reducedMotion="user">
      <div aria-hidden className="fit-stage w-full">
        <motion.div className="fit-inner" initial="hide" whileInView="show" viewport={{ once: true, amount: 0.3 }} variants={{ hide: {}, show: { transition: { delayChildren: 0.2, staggerChildren: 0.08 } } }}><ModuleArt slug={slug} /></motion.div>
      </div>
    </MotionConfig>
  );
}
