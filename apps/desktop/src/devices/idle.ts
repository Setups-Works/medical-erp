/** Idle lock (SEC-09): true once, the moment the computer has been idle for the limit; again only after activity. */
export function idleLockTracker(limitSeconds: number): (idleSeconds: number) => boolean {
  let locked = false;
  return (idleSeconds) => {
    if (limitSeconds <= 0 || idleSeconds < limitSeconds) {
      locked = false;
      return false;
    }
    if (locked) return false;
    locked = true;
    return true;
  };
}
