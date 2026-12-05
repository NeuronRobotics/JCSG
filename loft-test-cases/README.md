# Editable loft test cases

## Inspect and edit

- **`profiles/*.svg`** contains the source polygon geometry. These files belong in
  git and are read by the tests. Test runs never regenerate them.
- **`results/**/*.3mf`** contains generated loft solids, organized by test and
  parameter combination. These files are gitignored.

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
| L shape to oval | [L shape](profiles/l6.svg), [20-point oval](profiles/oval20.svg) |
| Large L-to-oval cases | [256-point oval](profiles/oval256.svg), [1,024-point oval](profiles/oval1024.svg) |
| Prism and unequal sampling | [Square](profiles/square4.svg), [subdivided square](profiles/square-subdivided8.svg), [dense edge](profiles/dense-edge104.svg) |

The U-shape test loads both profiles at Z=0, then moves the top profile to Z=6.
Its generated solid is under
`results/LoftTest/dissimilarUShapesWithUnequalVertexCountsFormWatertightLoft/`.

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

SVG fixtures are registered as Gradle test inputs, so editing them invalidates an
up-to-date test run. Generated results are test outputs, so deleting them also
causes regeneration. A filtered run updates only the cases it executes; run the
full command to refresh all results after editing a shared profile.

Only successful loft construction produces a 3MF. Contact, invalid-contour and
other expected-rejection tests have no valid solid to export. Low-level indexed
mesh and triangle-intersection tests remain Java fixtures because they are not
pairs of source profiles. Cap-only triangulation tests also have no closed solid
to export.
