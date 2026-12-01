// The head unit's map page, in CSS px: the viewport the backend tests lay the
// map out in.
export const HEAD_UNIT = { width: 853, height: 512 } as const;

// The host's default layout for a camera push: markerPos 70 above a 10 %
// bottom band, right-hand cards over 42.8 % of the width and none on the
// left, at the follow zoom and tilt, with the chevron's colour.
export const DEFAULT_LAYOUT = {
    zoom: 16,
    tilt: 55,
    markerPos: 70,
    bottomSafe: 0.1,
    rightSafe: 0.428,
    leftSafe: 0,
    markerColor: "#3367d6",
} as const;
