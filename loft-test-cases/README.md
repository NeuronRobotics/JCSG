# Editable loft test cases

## Inspect and edit

- **`profiles/*.svg`** contains the source polygon geometry. These files belong in
  git and are read by the tests. Test runs never regenerate them.
- **`results/<suite>/*.3mf`** contains generated loft solids. Each test suite has
  one folder; filenames include the test name and parameter combination. These
  files are gitignored.

Open a profile SVG in a browser or SVG editor to inspect its outline. Edit its
polygon points, save, then rerun the relevant test. The test loads the saved SVG,
applies its placement, rotation or scale, constructs the loft, and exports the
result for inspection in a 3MF viewer or slicer.

The test code supplies placements and test-specific winding/cyclic-order changes;
it does not supply a replacement outline when a profile cannot be loaded.
Geometry assertions still apply. For example, changing the square dimensions can
cause an analytic volume assertion to fail even though a 3MF was successfully
exported.

### Main profiles

| Test geometry | Editable profiles |
| --- | --- |
| Dissimilar U shapes | [Bottom U](profiles/u-bottom.svg), [top U](profiles/u-top.svg) |
| Nearest boundary connections | [Square](profiles/square4.svg), [diamond](profiles/diamond4.svg) |
| L shape to oval | [L shape](profiles/l6.svg), [20-point oval](profiles/oval20.svg) |
| Large L-to-oval cases | [256-point oval](profiles/oval256.svg), [1,024-point oval](profiles/oval1024.svg) |
| Prism and unequal sampling | [Square](profiles/square4.svg), [subdivided square](profiles/square-subdivided8.svg), [dense edge](profiles/dense-edge104.svg) |

The U-shape test loads both profiles at Z=0, then moves the top profile to Z=6.
Its generated solid is under
`results/LoftTest/dissimilarUShapesWithUnequalVertexCountsFormWatertightLoft--1.3mf`.

### L-to-oval Bezier loft

`BezierLoftTest.lShapeToOvalAlongSpatialBezier` loads `l6.svg` and `oval20.svg` and
uses 12 arc-length-spaced sections along this cubic path:

```text
start (0,0,0), control1 (0,0,30), control2 (30,10,60), end (40,20,90)
```

All models are together in `results/BezierLoftTest/`:

- `lShapeToOvalAlongSpatialBezier--straight-template.3mf`
- `lShapeToOvalAlongSpatialBezier--curved-loft.3mf`
- `lShapeToOvalAlongSpatialBezier--section-00.3mf` through `section-11.3mf`

The section files are thin monotone extrusions already positioned on the curve.
See [Bezier loft usage and editor persistence](../../docs/bezier-lofts.md).

### Compare correspondence modes

The public API is `eu.mihosoft.vrl.v3d.loft.Loft`. Its default
`SMOOTH_RULED` mode prevents finite contour arcs from collapsing onto opposite
corners and subdivides warped side patches. It prefers less-twisted correspondence
before shorter connections, without moving the source outlines.

`NEAREST_BOUNDARY` retains individually nearest edge-point matching for comparison.
`OPTIMIZED` retains original-vertex-only correspondence; `FAST` retains index/greedy
matching.

Select all `.3mf` files directly inside a suite folder to load them together.
For example:

```text
results/LoftContourRefinementTest/
  comparisons--oval20-H16-C1.3mf
  comparisons--oval20-H32-C128.3mf
  comparisons--oval20-H64-C128.3mf
  comparisons--oval1024-H16-C1.3mf
  comparisons--oval1024-H32-C128.3mf
  comparisons--oval1024-H64-C128.3mf
  comparisons--u-top-H16-C1.3mf
  comparisons--u-top-H32-C128.3mf
  comparisons--u-top-H64-C128.3mf
```

`H` is height resolution and `C` is uniform contour-parameter resolution.
`H16-C1` reproduces the previous source-knot-only tessellation; `H32-C128` is the
new default; `H64-C128` is a finer comparison. Additional comparisons are in:

- `results/LoftSmoothRuledTest/`, with `concaveComparisons--` filenames comparing
  `smooth-ruled` and `previous-nearest-boundary` for each profile.
- `results/LoftNearestBoundaryTest/`, with `nearestEdgeInteriorsAreActualConnectors--`
  filenames for the square/diamond case and `concaveComparisonsAndLargeBoundaryQueries--`
  filenames for U, L/oval and large-profile cases.

Connections remain straight. The default uses 32 height bands and merges 128
uniform contour parameters with the original paired corners. This adds at most
127 contour points per ring, rather than subdividing every interval of an
already dense profile. All original corners and outlines remain intact.

To request the finer comparison:

```java
Loft.SearchOptions options = new Loft.SearchOptions(16, 65536, 32, 64, 128);
CSG solid = Loft.polygons(first, second, Loft.Mode.SMOOTH_RULED, options);
```

The last two arguments set height and contour resolution. Set contour resolution
to `1` to retain only the original paired knots. Extra uniform samples below the
model tolerance on either profile are skipped. Phase ranking is independent of
this refinement, so adding resolution does not change the correspondence score.

Finer meshes improve the approximation, rather than bending the connections or
changing the SVG outlines. The search still rejects crossing candidates; it does
not promise tangent continuity or remove genuine hard-corner creases.

## Fixture format

Each SVG contains one closed `<polygon id="profile" points="...">`. Coordinates
are explicit doubles so tests retain intentional collinear vertices, dense
sampling and unequal point counts.

One SVG coordinate unit represents one model millimeter. SVG uses downward Y;
the fixture loader maps `(x, y)` to model `(x, -y, 0)`. Tests then place that flat
profile in 3D. The SVG viewport fits the outline for inspection.

Keep the outline as a polygon when saving from an editor. Paths, ellipses,
additional shapes and SVG transforms are outside this fixture format and cause a
load failure instead of being silently ignored. Apply placement in the test, or
edit the polygon coordinates directly. Fill and stroke styling do not change the
model geometry.

This deliberately avoids the normal SVG importer's contour simplification, which
would remove collinear or closely spaced points needed by the loft regressions.

## Run the tests

From the application repository root, with its Java build environment configured:

```sh
./gradlew :BowlerStudio:libraries:bowler-script-kernel:JCSG:test \
  --tests '*Loft*Test' \
  --tests '*PolygonTriangulationPrecisionTest'
```

To inspect just the dissimilar U-shaped profiles:

```sh
./gradlew :BowlerStudio:libraries:bowler-script-kernel:JCSG:test \
  --tests '*LoftTest.dissimilarUShapesWithUnequalVertexCountsFormWatertightLoft'
```

To regenerate the L-to-oval Bezier example:

```sh
./gradlew :BowlerStudio:libraries:bowler-script-kernel:JCSG:test \
  --tests '*BezierLoftTest.lShapeToOvalAlongSpatialBezier'
```

SVG fixtures are registered as Gradle test inputs, so editing them invalidates an
up-to-date test run. Generated results are test outputs, so deleting them also
causes regeneration. A filtered run updates only the cases it executes; it clears only the matching
`testName--*.3mf` files and leaves other tests in the suite folder alone. Run the
full command to refresh all results after editing a shared profile.

Only successful loft construction produces a 3MF. Contact, invalid-contour and
other expected-rejection tests have no valid solid to export. Low-level indexed
mesh and triangle-intersection tests remain Java fixtures because they are not
pairs of source profiles. Cap-only triangulation tests also have no closed solid
to export.
