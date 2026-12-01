// Web Mercator for the tests' oracles, written apart from camera-glide.ts and
// camera.ts so a test can check their projection against it.

// A latitude's Mercator y as a fraction of the world's height, growing north.
export function mercatorNorth(lat: number): number {
    return Math.log(Math.tan(Math.PI / 4 + (lat * Math.PI) / 360)) / (2 * Math.PI);
}
