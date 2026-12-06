// Regenerate the Standard map scheme's two bundled styles from the bundled bases.
//
// The palettes and the painting live in standard-map-styles.mjs, which holds the source of
// truth; the styles this writes are generated output, so change a colour there and run this
// script again.
//
// Usage: node scripts/build-standard-map-styles.mjs

import { readFile, writeFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { PALETTES, build } from "./standard-map-styles.mjs";

const mapDir = (name) => fileURLToPath(new URL(`../app/src/main/assets/map/${name}`, import.meta.url));

for (const [mode, palette] of Object.entries(PALETTES)) {
    const base = JSON.parse(await readFile(mapDir(`${mode}.json`), "utf8"));
    const out = mapDir(`standard-${mode}.json`);
    await writeFile(out, JSON.stringify(build(base, palette)));
    console.log(`wrote ${out}`);
}
