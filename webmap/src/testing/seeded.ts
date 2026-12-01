// A deterministic stand-in for Math.random (mulberry32), so a failure
// reproduces.
export function seeded(seed: number): () => number {
    const s = { v: seed >>> 0 };
    return () => {
        s.v = (s.v + 0x6d2b79f5) >>> 0;
        const a = Math.imul(s.v ^ (s.v >>> 15), 1 | s.v);
        const b = (a + Math.imul(a ^ (a >>> 7), 61 | a)) ^ a;
        return ((b ^ (b >>> 14)) >>> 0) / 4294967296;
    };
}
