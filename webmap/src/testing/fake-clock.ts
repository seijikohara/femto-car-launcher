import type { Schedule } from "../bridge";

// A fake clock and timer queue for the page's timer seam (Schedule). tick()
// advances the clock and flush() runs the timers that have come due — kept
// separate so a report can arrive between a timer's due time and its
// callback, as in a browser; advance() does both. A timer scheduled while
// flush() runs waits for the next flush(). The cancel schedule returns drops
// its timer, even one already due in a flush() that is running, as
// clearTimeout does; pending() counts the timers still waiting.
export function fakeClock(startMs = 0) {
    const clock = { now: startMs };
    const timers: Array<{ at: number; run: () => void; cancelled: boolean }> = [];
    const schedule: Schedule = (run, delayMs) => {
        const timer = { at: clock.now + delayMs, run, cancelled: false };
        timers.push(timer);
        return () => {
            timer.cancelled = true;
            const index = timers.indexOf(timer);
            if (index >= 0) timers.splice(index, 1);
        };
    };
    const tick = (ms: number): void => {
        clock.now += ms;
    };
    const flush = (): void => {
        for (const timer of timers.splice(0)) {
            if (timer.cancelled) continue;
            if (timer.at <= clock.now) timer.run();
            else timers.push(timer);
        }
    };
    const advance = (ms: number): void => {
        tick(ms);
        flush();
    };
    const pending = (): number => timers.length;
    return { now: (): number => clock.now, schedule, tick, flush, advance, pending };
}
