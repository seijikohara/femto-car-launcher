# Test resources

## `map-backdrop-osm{,-dark}.png` — still maps for the dashboard goldens

The dashboard goldens render the real UI, but not the real map: the map is a WebView, and Robolectric's WebView is a shadow with no Chromium behind it. A golden could therefore only ever show an empty map region — which looks nothing like the running app — and one that fetched live tiles would stop being deterministic, so it could not serve as a regression reference.

`DashboardScreenshotTest` substitutes this still through `MapPanel`'s `mapSurface` slot (null in production, where the live `WebMapView` renders). Everything else in the golden — cards, dock, overlays, map controls — is drawn by the current code, so a UI change shows up without touching this file. The self-marker chevron is a special case: the live page draws it into the WebView DOM, so the fixture (`MapBackdrop` / `SelfMarker` in `testfixtures/`) reproduces it on top of the still from the same placement inputs, mirroring `webmap/src/style.ts` (see `SelfMarkerAnchor`).

**Provenance.** Renders of this app's own map page (the built `webmap/` page with the bundled Standard styles and 3D buildings, in headless Chromium) drawing OpenFreeMap vector tiles (OpenStreetMap data under ODbL) over San Francisco, with every overlay hidden. Two of them, because the app swaps the map style with the theme: the Standard scheme's light style and its dark style. The dashboard fixtures place the fix and the reverse-geocoded address in the same city so the two agree.

Recapture only when the map's own appearance changes (a style or backend default). Draw the app's map page in the theme you are recapturing, either on a device (`adb shell cmd uimode night yes|no`, then a screenshot cropped clear of every overlay) or in a headless browser with the overlays hidden, at a large landscape-ish size. The backdrop image is scaled with `ContentScale.Crop`, so it must stay big enough for the widest golden (currently 2000 px) and square-ish enough for the portrait ones.

## `generator-manifest.json` — the screenshot catalog manifest both sides test against

One small catalog manifest in the shape `CatalogMatrix.kt` writes as `manifest.json` (`CatalogManifest`, encoded by `CatalogJson`) and the docs site's importer reads (`docs/scripts/import-catalog.ts`): two axes and two entries. Two tests read it. `CatalogMatrixTest` compares it, parsed as a JSON tree, with the encoding of the same manifest built in Kotlin, so formatting the file never breaks the test. `docs/scripts/import-catalog.test.ts` runs `isGeneratorManifest` and `importCatalog` over it, against the two images its `beforeEach` writes. A manifest field renamed or retyped on one side alone fails one of the two tests.

**Provenance.** Written by hand to match the generator's output for two entries, not rendered. It lives here rather than under `docs/` so that Gradle sees it as an input of the unit-test task.

Change it together with the manifest shape on both sides, and with the ids and images the TypeScript test expects.

## `offlinemap/` — vector tiles for the offline-map converter tests

Seven tiles in two forms each, named `<region>-<z>-<x>-<y>` in XYZ numbering:

- `*.sb.mvt.gz` is a tile exactly as a Geofabrik Shortbread MBTiles extract stores it (a gzip-compressed Mapbox Vector Tile in the Shortbread 1.0 schema).
- `*.omt.mvt.gz` is the expected conversion of that tile into the OpenMapTiles layers the bundled map styles read, gzip-compressed for size.

The seven were picked so that together they exercise nearly every branch of the conversion: Japanese and Greek names beside Latin ones, place classes from country to hamlet, every road class, rail and tram, aeroways, water, land cover, land use, boundaries, piers, ferries and buildings.

**Provenance.** Tiles from the Cyprus and Shikoku extracts on `download.geofabrik.de` (`*-shortbread-1.0.mbtiles`, fetched 2026-11-17), unmodified. © OpenStreetMap contributors, available under the Open Database License. The expected conversions came from the prototype converter that the Kotlin one was ported from; `ShortbreadConverterGoldenTest` pins them.

Regenerate the expected files only when a conversion rule changes on purpose: run `ShortbreadConverterGoldenTest` with the environment variable `FEMTO_UPDATE_GOLDENS=1`. The test rewrites the `*.omt.mvt.gz` files and then fails, so a regenerated file never passes unnoticed.

## `offlinemap/regions/` — the region list for the saved-regions tests

- `region-index-sample.json` has the shape of Geofabrik's region index (`https://download.geofabrik.de/index-v1.json`): a GeoJSON `FeatureCollection` whose features carry `id`, `parent`, `name` and `urls`, with a `MultiPolygon` each. It holds 22 of the 554 regions, picked for the cases the catalogue has to handle: roots, countries that exist only as sub-regions (Japan, Germany, Poland), a region with a file whose sub-regions have none (Bayern, California), ids with a slash whose `name` repeats the id and whose `parent` skips a level (`us/california`, `us/nevada`), a name with markup (`dolnoslaskie`), a region made of several polygons (Kantō), and a subtree with no file at all (Canada).
- `shortbread-regions-sample.json` has the shape of the committed snapshot `app/src/main/assets/map/offline/shortbread-regions.json`: the ids among those 22 that have a Shortbread file, with the file's size in bytes.

**Provenance.** The `properties` are copied unchanged from the index as fetched on 2026-11-19. The geometry is not Geofabrik's: every ring is replaced by its bounding box, which keeps the nesting (polygons, rings, `[longitude, latitude]` positions) and makes containment answers easy to read in a test. The sizes are the ones `scripts/update-shortbread-regions.mjs` recorded on the same day.

Regenerate only when the index changes shape. The tests pin names, parents and sizes from these files, so a regenerated fixture needs its expectations revisited.

## `routing/` — engine output for the turn hint tests

Three files, each BRouter's JSON for one short route exactly as its `FormatJson` wrote it, with the turn instruction mode the app sets:

- `brouter-left-hand.json`: 867 m across a roundabout in left-hand traffic, 38 points. A clockwise roundabout with exit number −2, then a right turn.
- `brouter-right-hand.json`: 336 m across a roundabout in right-hand traffic, 29 points. A right turn, a slight left turn, then a counter-clockwise roundabout with exit number 3 whose angle passes −180°.
- `brouter-no-turn.json`: 78 m without a turn, 3 points. The `voicehints` key is absent.

**Provenance.** Output of the vendored BRouter (`brouter/README.md` names the version) with the shipped `car-vario.brf` and `lookups.dat` and the target speed the app passes, on the routing data tiles `E130_N30.rd5` and `W10_N35.rd5` from `brouter.de/brouter/segments4/` as fetched in November 2026, unmodified. The tiles are OpenStreetMap data: © OpenStreetMap contributors, available under the Open Database License.

Regenerate only when the engine changes what it writes. No routing tile is committed, so no test can write these: run a search set up as `BRouterEngine` sets it up and save what `FormatJson(routingContext).format(track)` returns. The tests pin the rows above, so a regenerated file needs its expectations revisited.

## `i18n/translation-sources.lock` — the English text the translations were made from

One line per translatable piece of English source text in `src/main/res/values/strings.xml`, sorted by key: the key (`string/<name>`, `plurals/<name>/<quantity>`, `string-array/<name>/<index>`) and the first 8 hex digits of the SHA-256 of the text as the file writes it, with whitespace runs collapsed. `TranslationLockTest` fails when an English text no longer matches its hash, or when the lock and the translatable strings list different keys. Strings marked `translatable="false"` are not listed.

**Provenance.** Written by `./gradlew :app:updateTranslationLock`, which runs `TranslationLockWriter`, never by hand. The first lock was written when every translation matched the English text.

Refresh it only after the changed English text is translated in every language folder: the lock records that the translations caught up, and refreshing it before that hides the gap the test exists to catch.
