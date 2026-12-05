# Polygon lofting: design and research notes

## API and output

```java
CSG solid = Loft.polygons(first, second); // OPTIMIZED by default
double volume = solid.getVolume();
double surfaceArea = solid.getSurfaceArea();
```

The polygons remain at their existing positions. Inputs must be finite, simple,
planar contours without holes. Each contour must lie strictly on one side of the
other contour's plane. This excludes touching contours and an intersection of
the two planes through either contour. Coplanar contours cannot enclose volume
and are rejected, including disjoint coplanar contours.

Equal vertex counts use `Extrude.monotoneExtrude`. Optimized mode searches cyclic
correspondences; fast mode preserves index correspondence after anchor-preserving
winding normalization. Unequal counts use triangles that span both contours,
preserving their boundary edges without resampling. This is ribbon triangulation,
rather than general surface reconstruction.

```java
CSG fast = Loft.polygons(first, second, Loft.Mode.FAST);
Loft.SearchOptions options = new Loft.SearchOptions(16, 65536, 32);
CSG optimized = Loft.polygons(first, second, Loft.Mode.OPTIMIZED, options);
```

The three search options are maximum seam candidates, the full-grid state
threshold, and the band half-width. The shown values are the defaults. They bound
search coverage, rather than imposing an input vertex limit.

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

Boundary vertices are preserved in the constructed mesh. Native import/export may
simplify redundant vertices; the measured result is not an index-stable copy of
the input contours.

Geometric decisions use JCSG's `Plane.getEPSILON()` as a model-space length
tolerance, with its square for projected contour area. These are floating-point,
tolerance-based checks, rather than certified exact 3D predicates. Features and
clearances at or below that tolerance are outside the supported resolution.

## Optimized correspondence

`LoftOptimized` canonicalizes the cyclic starts, samples anchors on both contours,
and pairs each sampled anchor with its nearest opposing vertex. Sampling is
bounded by `maxSeams`. Canonicalization makes this candidate generation independent
of the input's cyclic starting index; it is not a rotation-invariant shape
registration method.

For unequal counts, each seam searches a two-index dynamic-programming grid.
The additive objective is squared cross-contour connection length. It is a
correspondence objective, rather than surface-area minimization.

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
  Among accepted DP candidates, the lowest-cost result is selected.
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

A full fixed-seam DP visits `O(n*m)` states. With the longer contour used for rows,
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
and a restricted set of solvable inputs. It is not used here because the requested
side triangulation uses the original boundary vertices and connections.

The implementation is **boundary-preserving ribbon lofting with bounded
correspondence optimization and explicit geometric validation**. This describes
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
thresholds. The final targeted run passed 44 tests; a separate shared-geometry and
native regression selection passed 71 tests.
