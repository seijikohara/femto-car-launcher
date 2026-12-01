// The intake of a host camera push (updateCamera), shared by both backends'
// follow machines: the position gate, the signal-gap rule, the bearing
// smoothing, the chevron's colour and staleness, and the normalisation of the
// pushed values; and the auto re-follow timer both machines run. The machines
// differ in how they move the camera (see follow-camera.ts and
// backends/googlemaps.ts), never in how they read a push or time a re-follow.
import { defaultSchedule, type Schedule } from "./bridge";
import {
    AUTO_REFOLLOW_MS,
    DEFAULT_FOLLOW_ZOOM,
    type FollowFix,
    type FollowPush,
    isPaddingOnlyReflow,
    isRealPosition,
    LOCATION_STALE_THRESHOLD_MS,
    smoothedBearing,
} from "./camera";
import { type ChevronHandles, setChevronColor } from "./chevron";

// What one accepted push tells a follow machine.
export interface FixIntake {
    // The push, normalised.
    fix: FollowFix;
    // The fix before this push, to tell a genuine GPS fix (the centre moves)
    // from a layout reflow (the centre holds, only the safe-area padding
    // changes) — see isPaddingOnlyReflow; null for the first push.
    previous: FollowFix | null;
    // The interval since the previous push, 0 for the first: the per-fix ease
    // lasts as long, so each ease finishes as the next fix lands
    // (followMotion).
    sinceLastFixMs: number;
    // The push arrived past LOCATION_STALE_THRESHOLD_MS after the previous
    // one: the bearing smoothing restarted from the raw value, and the camera
    // snaps (followMotion).
    signalGap: boolean;
    // The pushed zoom differs from the previous push's: while detached, that
    // is the host's +/- button.
    zoomStepped: boolean;
}

export interface FixIntakeHandle {
    // Take one push, or return null for one the Kotlin gate should already
    // have filtered (see isRealPosition): it never becomes the camera target,
    // and the last good fix stays.
    accept: (
        lat: number,
        lon: number,
        bearing: number,
        zoom: number,
        tilt: number,
        markerPos: number,
        bottomSafe: number,
        rightSafe: number,
        leftSafe: number,
        markerColor: string,
    ) => FixIntake | null;
    // Wall-clock ms of the last accepted push; 0 until the first. The stale
    // ticker ages it to grey the chevron.
    lastFixMs: () => number;
    // The last accepted push, kept so a re-attach can ease the camera home
    // without waiting for the next fix; null until the first.
    lastFix: () => FollowFix | null;
}

export function createFixIntake(chevron: ChevronHandles): FixIntakeHandle {
    // Mutable intake state in one const holder (let/var are banned — see the
    // lint block in vite.config.ts and no-let.js).
    const state = {
        lastFixMs: 0,
        // The bearing last applied to the camera, for jitter smoothing; null
        // until the first fix (and reset after a signal gap) so those adopt
        // the raw value.
        lastBearing: null as number | null,
        lastFix: null as FollowFix | null,
    };
    return {
        accept(
            lat,
            lon,
            bearing,
            zoom,
            tilt,
            markerPos,
            bottomSafe,
            rightSafe,
            leftSafe,
            markerColor,
        ) {
            if (!isRealPosition(lat, lon)) return null;
            // Captured before state.lastFix below is overwritten with this
            // push.
            const previous = state.lastFix;
            // Measure the inter-fix interval BEFORE refreshing lastFixMs.
            const now = Date.now();
            const sinceLastFixMs = state.lastFixMs > 0 ? now - state.lastFixMs : 0;
            const signalGap = sinceLastFixMs > LOCATION_STALE_THRESHOLD_MS;
            if (signalGap) state.lastBearing = null;
            // A fresh fix: re-colour the chevron, feed the ripple the same
            // colour, and clear any stale greyout from a prior signal gap.
            setChevronColor(chevron, markerColor);
            state.lastFixMs = now;
            chevron.el.classList.remove("stale");
            const heading = smoothedBearing(state.lastBearing, bearing || 0);
            state.lastBearing = heading;
            const fix: FollowFix = {
                lon,
                lat,
                heading,
                zoom: Number.isFinite(zoom) ? zoom : DEFAULT_FOLLOW_ZOOM,
                tilt: tilt || 0,
                markerPos: markerPos || 0,
                bottomSafe: bottomSafe || 0,
                rightSafe: rightSafe || 0,
                leftSafe: leftSafe || 0,
            };
            state.lastFix = fix;
            // No previous push counts as zoom 0, which never steps.
            const previousZoom = previous?.zoom ?? 0;
            return {
                fix,
                previous,
                sinceLastFixMs,
                signalGap,
                zoomStepped: previousZoom > 0 && fix.zoom !== previousZoom,
            };
        },
        lastFixMs: () => state.lastFixMs,
        lastFix: () => state.lastFix,
    };
}

// The followMotion input for one accepted push, built the same way by both
// follow machines: [firstCamera] is the machine's own (no camera placed yet),
// and [reflowRemainingMs] the chevron glide's time left, read once by the
// caller (MarkerTransition.remainingMs).
export function followPushOf(
    intake: FixIntake,
    firstCamera: boolean,
    reflowRemainingMs: number,
): FollowPush {
    return {
        firstCamera,
        signalGap: intake.signalGap,
        // A dashboard layout change (dock position, card visibility, driver
        // side) re-pushes the SAME fix with only the padding changed.
        reflow: isPaddingOnlyReflow(intake.previous, intake.fix),
        sinceLastFixMs: intake.sinceLastFixMs,
        reflowRemainingMs,
    };
}

// The auto re-follow of a detached camera: [onRefollow] runs AUTO_REFOLLOW_MS
// after the last arm(), unless cancel() comes first. arm() restarts the delay.
export interface RefollowTimer {
    arm: () => void;
    cancel: () => void;
}

export function createRefollowTimer(
    onRefollow: () => void,
    schedule: Schedule = defaultSchedule,
): RefollowTimer {
    // The pending timer's cancel, null while none is pending: at most one
    // re-follow is ever pending, since arm() cancels the last before it
    // schedules the next.
    const timer = { cancelPending: null as (() => void) | null };
    const cancel = (): void => {
        timer.cancelPending?.();
        timer.cancelPending = null;
    };
    return {
        arm(): void {
            cancel();
            timer.cancelPending = schedule(() => {
                timer.cancelPending = null;
                onRefollow();
            }, AUTO_REFOLLOW_MS);
        },
        cancel,
    };
}
