import type { Schedule } from "../bridge";

// A fake clock and timer queue for the page's timer seam (Schedule). tick()
// advances the clock and flush() runs the timers that have come due — kept
// separate so a report can arrive between a timer's due time and its
// callback, as in a browser; advance() does both. A timer scheduled while
// flush() runs waits for the next flush().
export function fakeClock(startMs = 0) {
    const clock = { now: startMs };
    const timers: Array<{ at: number; run: () => void }> = [];
    const schedule: Schedule = (run, delayMs) => {
        timers.push({ at: clock.now + delayMs, run });
    };
    const tick = (ms: number): void => {
        clock.now += ms;
    };
    const flush = (): void => {
        for (const timer of timers.splice(0)) {
            if (timer.at <= clock.now) timer.run();
            else timers.push(timer);
        }
    };
    const advance = (ms: number): void => {
        tick(ms);
        flush();
    };
    return { now: (): number => clock.now, schedule, tick, flush, advance };
}
