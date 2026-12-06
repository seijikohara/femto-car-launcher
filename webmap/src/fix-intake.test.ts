// Pins the push intake both follow machines share: the position gate, the
// signal-gap rule, the bearing smoothing, the normalisation and the zoom-step
// flag; and their re-follow timer, on the fake clock. Expected values are worked out by hand from the rules, not computed
// with camera.ts. The test environment has no DOM, so the chevron is a stub.
import { afterEach, beforeEach, describe, expect, it, vi } from "vite-plus/test";
import { createFixIntake, createRefollowTimer, followPushOf } from "./fix-intake";
import { fakeClock } from "./testing/fake-clock";

// Stands in for the HTMLElement global (stubbed in beforeEach), so the
// chevron's element passes as one without a cast. It carries only the
// members the intake touches.
class StubHTMLElement {
    readonly classList = { remove: vi.fn<(token: string) => void>() };
    readonly style = { setProperty: vi.fn<(name: string, value: string) => void>() };
}

function chevronStub() {
    const el = new StubHTMLElement();
    if (!(el instanceof HTMLElement)) throw new Error("HTMLElement is not stubbed");
    return { el, path: null };
}

// One push with the layout the tests do not vary.
function push(
    intake: ReturnType<typeof createFixIntake>,
    {
        lat = 35.681,
        lon = 139.767,
        bearing = 10,
        zoom = 17,
        tilt = 45,
        bottomSafe = 0.2,
        rightSafe = 0.3,
        color = "#112233",
    } = {},
) {
    return intake.accept(lat, lon, bearing, zoom, tilt, 50, bottomSafe, rightSafe, 0, color);
}

beforeEach(() => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(1_000_000);
    vi.stubGlobal("HTMLElement", StubHTMLElement);
});

afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
});

describe("the fix intake", () => {
    it("drops an unreal position and keeps the last fix", () => {
        const chevron = chevronStub();
        const intake = createFixIntake(chevron);
        const first = push(intake);
        vi.setSystemTime(1_001_000);
        expect(push(intake, { lat: Number.NaN })).toBeNull();
        expect(push(intake, { lon: 181 })).toBeNull();
        expect(intake.lastFix()).toBe(first?.fix);
        expect(intake.lastFixMs()).toBe(1_000_000);
        expect(chevron.el.classList.remove).toHaveBeenCalledTimes(1);
    });

    it("reports nothing before the first push", () => {
        const intake = createFixIntake(chevronStub());
        expect(intake.lastFix()).toBeNull();
        expect(intake.lastFixMs()).toBe(0);
    });

    it("measures the first push as no interval and no gap", () => {
        const intake = createFixIntake(chevronStub());
        const first = push(intake);
        expect(first).toMatchObject({
            previous: null,
            sinceLastFixMs: 0,
            signalGap: false,
            zoomStepped: false,
        });
        expect(intake.lastFixMs()).toBe(1_000_000);
    });

    it("hands over the fix before this push, and the interval since it", () => {
        const intake = createFixIntake(chevronStub());
        const first = push(intake);
        vi.setSystemTime(1_000_250);
        const second = push(intake, { lat: 35.682 });
        expect(second?.previous).toBe(first?.fix);
        expect(second?.previous?.lat).toBe(35.681);
        expect(second?.fix.lat).toBe(35.682);
        expect(second?.sinceLastFixMs).toBe(250);
        expect(intake.lastFix()).toBe(second?.fix);
        expect(intake.lastFixMs()).toBe(1_000_250);
    });

    it("smooths a small turn and restarts from the raw bearing after a signal gap", () => {
        const intake = createFixIntake(chevronStub());
        push(intake, { bearing: 10 });
        // 10 s is the threshold itself: still no gap, so half the turn.
        vi.setSystemTime(1_010_000);
        const smoothed = push(intake, { bearing: 20 });
        expect(smoothed?.signalGap).toBe(false);
        expect(smoothed?.fix.heading).toBe(15);
        // One ms past it: a gap, and the raw bearing.
        vi.setSystemTime(1_020_001);
        const afterGap = push(intake, { bearing: 30 });
        expect(afterGap?.signalGap).toBe(true);
        expect(afterGap?.fix.heading).toBe(30);
    });

    it("normalises missing values to their defaults", () => {
        const intake = createFixIntake(chevronStub());
        const fix = push(intake, {
            bearing: Number.NaN,
            zoom: Number.NaN,
            tilt: Number.NaN,
            bottomSafe: Number.NaN,
            rightSafe: Number.NaN,
        })?.fix;
        // The zoom falls back to DEFAULT_MAP_ZOOM in DisplaySettings.kt.
        expect(fix).toEqual({
            lon: 139.767,
            lat: 35.681,
            heading: 0,
            zoom: 16,
            tilt: 0,
            markerPos: 50,
            bottomSafe: 0,
            rightSafe: 0,
            leftSafe: 0,
        });
    });

    it("flags a zoom change after a pushed zoom, never the first", () => {
        const intake = createFixIntake(chevronStub());
        expect(push(intake, { zoom: 15 })?.zoomStepped).toBe(false);
        expect(push(intake, { zoom: 15 })?.zoomStepped).toBe(false);
        expect(push(intake, { zoom: 16 })?.zoomStepped).toBe(true);
        // A zoom of 0 counts as none pushed: the next change does not step.
        push(intake, { zoom: 0 });
        expect(push(intake, { zoom: 14 })?.zoomStepped).toBe(false);
    });

    it("colours the chevron and clears its greyout on every push", () => {
        const chevron = chevronStub();
        const intake = createFixIntake(chevron);
        push(intake, { color: "#abcdef" });
        expect(chevron.el.style.setProperty).toHaveBeenCalledWith("--marker-color", "#abcdef");
        expect(chevron.el.classList.remove).toHaveBeenCalledWith("stale");
    });
});

describe("followPushOf", () => {
    it("tells a padding-only reflow from a moved fix", () => {
        const intake = createFixIntake(chevronStub());
        push(intake);
        vi.setSystemTime(1_000_100);
        const reflow = push(intake, { rightSafe: 0 });
        expect(reflow && followPushOf(reflow, false, 40)).toEqual({
            firstCamera: false,
            signalGap: false,
            reflow: true,
            sinceLastFixMs: 100,
            reflowRemainingMs: 40,
        });
        const moved = push(intake, { lat: 35.682, rightSafe: 0.3 });
        expect(moved && followPushOf(moved, true, 0)).toMatchObject({
            firstCamera: true,
            reflow: false,
        });
    });
});

// The product's re-follow delay, 15 s after the last gesture.
const REFOLLOW_DELAY_MS = 15_000;

function setupTimer() {
    const clock = fakeClock();
    const onRefollow = vi.fn<() => void>();
    const timer = createRefollowTimer(onRefollow, clock.schedule);
    return { clock, onRefollow, timer };
}

describe("the re-follow timer", () => {
    it("re-follows once, the delay after it is armed", () => {
        const { clock, onRefollow, timer } = setupTimer();
        timer.arm();
        clock.advance(REFOLLOW_DELAY_MS - 1);
        expect(onRefollow).not.toHaveBeenCalled();
        clock.advance(1);
        expect(onRefollow).toHaveBeenCalledTimes(1);
        clock.advance(REFOLLOW_DELAY_MS * 2);
        expect(onRefollow).toHaveBeenCalledTimes(1);
    });

    it("counts the delay again from each arm", () => {
        const { clock, onRefollow, timer } = setupTimer();
        timer.arm();
        clock.advance(10_000);
        timer.arm();
        clock.advance(10_000);
        expect(onRefollow).not.toHaveBeenCalled();
        clock.advance(5_000);
        expect(onRefollow).toHaveBeenCalledTimes(1);
    });

    it("never re-follows once cancelled, until armed again", () => {
        const { clock, onRefollow, timer } = setupTimer();
        timer.arm();
        clock.advance(10_000);
        timer.cancel();
        clock.advance(REFOLLOW_DELAY_MS * 2);
        expect(onRefollow).not.toHaveBeenCalled();
        timer.arm();
        clock.advance(REFOLLOW_DELAY_MS);
        expect(onRefollow).toHaveBeenCalledTimes(1);
    });

    it("keeps one timer pending however often it is armed", () => {
        const { clock, onRefollow, timer } = setupTimer();
        for (const _ of Array.from({ length: 50 })) {
            timer.arm();
            clock.advance(100);
        }
        expect(clock.pending()).toBe(1);
        clock.advance(REFOLLOW_DELAY_MS);
        expect(onRefollow).toHaveBeenCalledTimes(1);
        expect(clock.pending()).toBe(0);
    });

    it("leaves no timer pending once cancelled", () => {
        const { clock, timer } = setupTimer();
        timer.arm();
        timer.cancel();
        expect(clock.pending()).toBe(0);
    });

    it("takes a cancel with nothing armed in its stride", () => {
        const { clock, onRefollow, timer } = setupTimer();
        timer.cancel();
        timer.cancel();
        clock.advance(REFOLLOW_DELAY_MS);
        expect(onRefollow).not.toHaveBeenCalled();
    });
});
