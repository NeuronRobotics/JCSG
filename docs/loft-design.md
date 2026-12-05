# Polygon lofting: design and research notes

## API and output

```java
import eu.mihosoft.vrl.v3d.loft.Loft;

CSG solid = Loft.polygons(first, second); // SMOOTH_RULED by default
double volume = solid.getVolume();
double surfaceArea = solid.getSurfaceArea();
```

The polygons remain at their existing positions. Inputs must be finite, simple,
planar contours without holes. Each contour must lie strictly on one side of the
other contour's plane. This excludes touching contours and an intersection of
the two planes through either contour. Coplanar contours cannot enclose volume
and are rejected, including disjoint coplanar contours.

All loft implementation classes live in `eu.mihosoft.vrl.v3d.loft`. `Loft` is the
public entry point; correspondence and validation helpers remain package-private.

The default `SMOOTH_RULED` mode spreads correspondence continuously around both
outlines and subdivides straight ruled side patches. `NEAREST_BOUNDARY` instead
prioritizes individually nearest edge-point connections. `OPTIMIZED` searches
original-vertex correspondences; `FAST` retains index/greedy correspondence.
The modes retain the input outlines, and use shared `Extrude.monotoneExtrude` for
matched rings. Ruled mode adds points along straight generators, rather than
bending the connections into curves.

```java
CSG fast = Loft.polygons(first, second, Loft.Mode.FAST);
Loft.SearchOptions options = new Loft.SearchOptions(16, 65536, 32, 64, 128);
CSG finer = Loft.polygons(first, second, Loft.Mode.SMOOTH_RULED, options);
```

The options are maximum seam/phase candidates, the DP full-grid state threshold,
the DP band half-width, height subdivisions (`surfaceSegments`), and uniform
contour subdivisions (`contourSegments`). Defaults are 32 height and 128 contour
segments; the example requests 64 height segments. The three- and four-argument
constructors remain available and default contour resolution to 128. Ruled mode
uses phase and surface resolution; the two DP budgets apply to other modes.
Contour resolution `1` retains source knots only. These are search/resolution
controls, rather than input vertex limits.

## Implemented checks

- Validate planarity and contour simplicity before triangulation.
- Preserve cyclic order when choosing the next opposing connection.
- Check side triangles for intersections, including overlap beyond the intended
  shared edge or vertex of adjacent faces. A spatial index reduces candidate
  pairs; it does not remove the quadratic worst case.
- Triangulate validated caps independently. Strict opposing-plane separation
  excludes intersections between cap interiors and side triangles; side vertices
  lie on the cap boundaries or strictly in the opposing halfspace.
- Build the final vertex-index mesh with the shared
  `CSG.processPolygonsToTriangles(..., CSG.VertexIndexing.EXACT)` method. Other
  CSG callers retain the contact-distance indexing default. Exact indexing avoids
  silently welding distinct loft vertices on the contact-distance grid.
- Before native import, check that each indexed mesh edge has exactly two uses in
  opposite directions. This is an edge-closure check, not a complete vertex-link
  manifold certificate.
- Pass the mesh through Manifold for native validity checking, volume and surface
  area. Propagate native failures and reject nonpositive or nonfinite metrics.

The returned solid retains the validated constructed mesh. Native measurements
are copied onto that mesh instead of replacing its correspondence with native
retriangulation. A later native export/import can still simplify redundant
vertices; exported index numbering is not a correspondence API.

Geometric decisions use JCSG's `Plane.getEPSILON()` as a model-space length
tolerance, with its square for projected contour area. These are floating-point,
tolerance-based checks, rather than certified exact 3D predicates. Features and
clearances at or below that tolerance are outside the supported resolution.

## Smooth ruled correspondence

Nearest connections alone can create pinches. In the previous 1,024-point L/oval
output, one top vertex was the apex of a fan spanning roughly 44% of the L
perimeter. Increasing oval resolution did not remove that many-to-one mapping.
A separate defect came from approximating a warped ruled patch with just two
triangles: its diagonal became a visible artificial crease.

`LoftSmoothRuled` addresses both causes:

1. Parameterize each outline by normalized arc length and sample bounded cyclic
   phases. Merge the original vertex parameters from both profiles into common
   rings, inserting points along existing edges. Every original corner remains
   exact. Both contours advance on every interval, so a finite boundary arc
   cannot collapse onto one opposite corner.
2. Rank candidate phases first by their worst bilinear-patch corner-normal
   variation, then by integrated squared connector distance. Normal variation is
   an intrinsic twist score independent of tessellation count. This is a
   lexicographic smoothness preference, rather than an arbitrary weighted sum or
   a global optimality guarantee. The L/oval regression requires less diagonal
   creasing than distance-only phase selection, with less than 5% extra integrated
   squared distance for that fixture.
3. After phase ranking, merge uniformly spaced parameters into the original
   paired linear segments. Keep every original corner exactly, and use the same
   interpolation parameter on both outlines. At most `contourSegments-1` points
   are added per ring, independently of the number of original intervals. New
   samples too close to either the previous accepted or next original point on
   either ring are skipped within model tolerance. Phase scores remain unchanged.
4. Build height bands through linear interpolation of matched endpoint pairs.
   All sampled generator lines remain straight. Reuse exact refined endpoint
   rings for shared cap triangulation, and check the entire generated side mesh
   for intersections before native measurement.

For a patch with endpoint edges `(a0,a1)` and `(b0,b1)`, using `h` height bands
bounds the positional discrepancy from its bilinear surface by
`|a0-a1-b0+b1|/(4*h)`. The formula applies to each resulting contour subpatch.
Refining height alone has a normal-angle limit when patches remain wide, so the
default also refines around the contours. For example, the coarse L/oval fixture
still had an 11.8-degree internal diagonal crease at 64 height bands with source
knots only; refining both directions reduces it to about 3.1 degrees.

These are tessellation controls, not a C1 continuity or absolute normal-angle
guarantee. Original polygon corners remain real creases. Both resolutions refine
the same piecewise-bilinear correspondence without changing the source outlines
or introducing curved generators.

Opposing normalized knots within `EPSILON/max(perimeters)` can share a parameter
while retaining their exact original corner positions. Same-contour corners are
never discarded. Remaining intervals that cannot be represented above the model
tolerance are rejected, rather than silently collapsed.

Mapping work is `O(maxSeams*(n+m)*log(n+m))`, and the side mesh has
`O(surfaceSegments*(n+m+contourSegments))` triangles. Complete intersection checking still has a
quadratic worst case. Uniform phase sampling is bounded; canonical starts make
it independent of cyclic input labels, but do not guarantee selection of the
same geometric phase under every rigid rotation.

### L/oval regression measurements

The following use unchanged SVG outlines and the same ranked correspondence.
Angles measure the largest internal diagonal crease, excluding genuine corners
between source-profile edges.

| Profile | Previous H16/C1 | Default H32/C128 | Fine H64/C128 |
| --- | ---: | ---: | ---: |
| L to oval20 | 14.51 degrees | 6.13 degrees | 3.06 degrees |
| L to oval1024 | 10.81 degrees | 5.44 degrees | 2.72 degrees |
| Dissimilar U shapes | 29.75 degrees | 5.62 degrees | 4.33 degrees |

The paired-ring vertex counts change from 25 to 144, 1,029 to 1,148, and 17 to 136,
respectively. Refinement therefore helps coarse profiles without multiplying every
interval of already dense profiles. More surface samples still increase mesh
size, intersection-checking cost, and export time.

For the dense fixture, one local public-API measurement was approximately 3.1,
7.6 and 16.3 seconds for the three settings, including validation and Manifold
measurements but excluding 3MF export. These observations are not timing limits.

Comparison 3MFs are together in `loft-test-cases/results/LoftContourRefinementTest/`,
with filenames such as `comparisons--oval20-H32-C128.3mf`. Each test suite has a
single output folder, with the test name included in every filename.

## Nearest boundary correspondence

`LoftNearestBoundary` projects each original vertex to the nearest point on the
opposing contour's line segments, including segment interiors. Segment queries
use a spatial index in the target polygon's own plane. For a planar boundary, the
normal-distance component is constant, so plane-local nearest queries have the
same minimizer as 3D distance without losing pruning to the interplane gap.

Refinement is one bidirectional pass over original vertices only. Insertions are
sorted along their existing edges, nearby endpoints are snapped, and duplicate
insertions are merged with `Plane.getEPSILON()`. Distance ties within that tolerance
are resolved geometrically from a fixed minimum, rather than by input index order.
At most `n+m` points are added in total; new points do not recursively generate
more projections. Caps and sides use the same refined contours.

The search first maximizes distinct retained original-to-nearest-boundary
connections, then minimizes summed squared connector lengths. A mutual nearest
pair is one distinct connection. The two objectives are lexicographic; there is
no arbitrary weight trading an exact nearest match against connection length.
Nearest accuracy is within the model tolerance used for snapping and ties.

Not every nearest pair can coexist with cyclic order and a non-crossing mesh.
The preference applies to candidates found by the bounded search, rather than
forcing incompatible pairs or guaranteeing a global optimum. Fallbacks retain
the refined contours. This improves straight-line correspondence; it does not
make the surface curved or guarantee tangent continuity.

The square/diamond regression realizes all eight nearest original-vertex
connections. A square-corner connection shortens from `sqrt(14)` (about 3.742) to
`sqrt(9.5)` (about 3.082) by landing at the interior of a diamond edge. Separate
3MF comparisons cover the diamond, dissimilar U shapes and L/oval cases.

## Optimized correspondence

`LoftOptimized` canonicalizes the cyclic starts, samples anchors on both contours,
and pairs each sampled anchor with its nearest opposing vertex. Sampling is
bounded by `maxSeams`. Canonicalization makes this candidate generation independent
of the input's cyclic starting index; it is not a rotation-invariant shape
registration method.

For unequal counts, each seam searches a two-index dynamic-programming grid.
The original-vertex additive objective is squared cross-contour connection
length. Nearest-boundary mode additionally prioritizes nearest-pair matches as
described above. These are correspondence objectives, rather than surface-area
minimization.

- Grids within `fullGridCells` use every state, with a narrower band also offered
  as an alternative when it differs from the full grid.
- Larger grids use progress bands of `bandWidth` and twice that width. Every
  original boundary vertex is retained; the search states, not the contours, are
  restricted.
- The unrestricted minimum is tried first. If it cannot supply a valid improving
  candidate, a deferred-closing path family supplies an alternative. Deferring
  closure is a search heuristic, not a necessary condition for a valid ribbon;
  an early-closing embedded prism is covered by a regression test.
- Repeated cross-contour bridges are rejected before candidate selection. They
  can create a topological pinch even when pairwise face intersections occur
  only along shared edges.
- Complete candidates undergo independent geometric intersection checking.
  Among accepted DP candidates, the best correspondence score is selected.
- If no DP candidate passes, collision-aware greedy walks are tried over the
  seams in both directions, beginning from the shorter contour. This fallback
  accepts the first valid result, rather than optimizing all fallback results.

For equal counts, candidates are cyclic correspondences constructed exclusively
through `Extrude.monotoneExtrude`, with the same geometric acceptance checks.

These are bounded candidate searches. A lower-cost path prefix can rule out a
more expensive prefix needed for an embedded completion. Retaining one prefix
per DP state therefore does not solve collision-constrained global optimization.
Failure means no valid candidate was found within these policies and budgets,
rather than proving that no loft exists.

`LoftGreedy` implements the explicit `FAST` mode. Its fixed first-vertex anchor can
still reject some otherwise valid concave inputs. Optimized mode resolves the
previous L/oval concave-anchor failure and is tested across cyclic relabellings,
reversals and translations.

## Complexity and shared geometry

Using working-contour counts after any refinement, a full fixed-seam DP visits `O(n*m)` states. With the longer contour used for rows,
a width-`w` band uses `O(max(n,m)*min(min(n,m),w))` states, up to boundary constants.
Costs use rolling rows; reconstruction stores one predecessor byte per visited
state. Seam and path-family budgets multiply that work. Candidate intersection
checks remain quadratic in the worst case when many triangle bounds overlap.

Cap triangulation reuses the existing JTS constrained-Delaunay implementation in
`PolygonUtil`. The shared implementation now maps projected coordinates directly
to original boundary vertices. This avoids transform-round-trip drift and replaces
the previous per-triangle linear boundary lookup with expected constant-time map
lookup. It does not introduce another triangulator. Cap triangulation and native
processing retain their own complexity costs.

## Literature comparison

This is a scoped review of primary papers and current library documentation,
checked on 2026-12-05. It does not establish a universal state-of-the-art algorithm
for this combination of constraints. No directly comparable 2020-or-later method
with all these guarantees was verified in the review.

### Optimal ribbon tiling

Fuchs, Kedem and Uselton, **Optimal surface reconstruction from planar contours**
(1977), reduce optimal two-contour tiling to minimum-cost cycles in a directed
toroidal graph. The publisher abstract and the discussion in Zou et al. were
verified; the original full text was not accessible.

For a fixed seam, the standard two-index dynamic program has `O(n*m)` states and
two advancing transitions per state. It optimizes an additive objective, such as
triangle area or connection length. Fixed-seam optimization is not cyclic global
optimization. A shortest path also does not certify that the resulting triangles
are geometrically nonintersecting.

Source: https://doi.org/10.1145/359842.359846

### General 3D polygon triangulation

Zou, Ju and Carr, **An algorithm for triangulating multiple 3D polygons** (2013),
explicitly distinguish topological triangulations from embedded surfaces. Section
3.1 permits a manifold triangulation to be self-intersecting. Section 4.2 gives a
nonintersection construction by restricting triangles to faces of a common
Delaunay tetrahedralization. Boundary-edge protection can require subdivisions;
section 6 notes that this restricted candidate set can have no solution.

This is a substantially more complex solver than two-ring ribbon tiling, with
high-polynomial general dynamic programming. It is not a simple replacement for
large contours with unchanged boundary vertices. The paper's NP-hardness
statement concerns general spatial polygon triangulation; it must not be
presented as a proved bound for this exact two-planar-contour problem.

Source: https://www.cse.wustl.edu/~taoju/research/triangulate_final.pdf

### Nonparallel contour reconstruction

Liu, Bajaj, Deasy, Low and Ju, **Surface Reconstruction From Non-parallel Curve
Networks** (2008), build surfaces through plane arrangements and medial axes.
Their initial construction is intersection-free, but introduces vertices and can
produce disconnected components. Section 6 states that later mesh improvement
can lose the nonintersection property. This solves a broader reconstruction
problem instead of a connected two-ring, original-vertex-only loft.

Source: https://www.cse.wustl.edu/~taoju/research/eg_paper_final.pdf

### Modern correspondence objectives

Holloway, Grimm and Ju, **Template-based Surface Reconstruction from
Cross-sections** (2016), use candidate-limited correspondence with both fitting
and shape-consistency costs. Their application allows inexact interpolation and
requires a template. It supports considering continuity and shape, instead of
independently snapping every vertex to its nearest neighbor, but supplies no
exact two-ring loft guarantee.

Source: https://www.cse.wustl.edu/~taoju/research/CtrSufDef.pdf

### Current library practice

- VTK's `vtkRuledSurfaceFilter` offers point-walk and arc-length resampling modes.
  Its distance cutoff can leave holes. It is precedent for a practical walk,
  rather than a watertightness or nonintersection guarantee.
  https://vtk.org/doc/nightly/html/classvtkRuledSurfaceFilter.html
- CGAL Polygon Mesh Processing treats self-intersection detection separately
  from mesh topology and demonstrates exact-predicate kernels.
  https://doc.cgal.org/latest/Polygon_mesh_processing/index.html
- Manifold's `Extrude` documentation warns that high twist with too few divisions
  can self-intersect and that this is not checked there. Native manifold status
  and positive volume must not replace geometric intersection checking.
  https://manifoldcad.org/docs/html/classmanifold_1_1_manifold.html

## Remaining alternatives

Broader seam sampling, wider bands, or larger full-grid thresholds can improve
coverage but increase work. The implemented optimization follows contour-tiling
practice while keeping these choices explicit. None supplies completeness or
collision-constrained optimality.

A Delaunay-restricted construction offers a stronger by-construction geometric
guarantee, at the cost of additional machinery, possible boundary subdivisions,
and a restricted set of solvable inputs. It is not used here; nearest-boundary
refinement only subdivides existing boundary edges and reuses the ribbon search,
instead of introducing a general tetrahedralization-based reconstruction.

The implementation is **boundary-preserving lofting with bounded correspondence
optimization, explicit geometric validation, and optional ruled-surface refinement**. This describes
its guarantees more accurately than a universal state-of-the-art claim.

## Validation coverage

Geometric loft cases load their profile coordinates from editable SVG files in
`loft-test-cases/profiles/`, then apply test-specific 3D placements. The SVGs are
source fixtures, not regenerated snapshots. Successful cases export their tested
solids as gitignored 3MF files under `loft-test-cases/results/`. See the
[manual inspection guide](../loft-test-cases/README.md) for editing and rerunning
individual cases.

Tests cover analytic prism volume and area, unequal collinear boundary
subdivision, winding, a 27-case L/oval position-and-orientation matrix, 108
L-anchor/oval-relabelling/reversal/position combinations, both modes, full-grid
and forced-banded search, early closure, parallel and nonparallel plane rejection,
invalid contours, shared-simplex intersections in rotated frames, raw edge closure,
native failure propagation, and invalid native measurements.

Shared-code regressions cover exact versus contact-distance indexing, signed zero,
original oblique boundary coordinates, collinear boundaries in both windings, and
a valid `1e-5`-scale loft that contact-distance indexing previously erased. A
highly nonuniform boundary with 101 vertices concentrated in a `0.004`-unit edge
segment also preserves analytic prism volume and area.

L-to-oval tests use 256 and 1,024 oval vertices in horizontal and vertical
orientations. A local optimized-mode run measured approximately 0.66 to 0.72
seconds for the 1,024-point cases, including native measurement and test assertions.
These are observations on this machine, not asymptotic guarantees or benchmark
thresholds. That original-vertex run preceded nearest-boundary refinement. Nearest-boundary
mode can create substantially more side triangles: the 1,024-point L/oval case
refines to roughly 1,900 side triangles and measured about 3.1 to 3.3 seconds in a
later warmed run. Refinement itself was about 14 milliseconds; candidate search
and intersection checking dominate the cost.

The dense boundary tests exposed cancellation in the common polygon-plane normal
calculation. `Plane.computeNormal` now sums translation-relative area vectors,
which preserves concave winding while avoiding large absolute-coordinate
products. A minimized narrow-fan regression verifies that faces meeting only at
an apex are accepted without loosening intersection tolerances.
