package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.neuronrobotics.manifold3d.CSGManifold3d;

import eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil;

/** Lofting of two simple planar contours at their existing positions. */
public final class Loft {
	private Loft() {
	}

	/** Straight ruled correspondence, nearest refinement, original-vertex search, or greedy correspondence. */
	public enum Mode {
		/** One-to-one arc-length correspondence with straight, subdivided ruled sides. */
		SMOOTH_RULED,
		/** Insert nearest edge-interior points and prioritize their connectors. */
		NEAREST_BOUNDARY,
		/** Search original-vertex correspondences without inserting boundary points. */
		OPTIMIZED,
		/** Retain original vertices with index/greedy correspondence. */
		FAST
	}

	/** Who checks that the generated sides do not self-intersect. */
	enum Validation {
		/** Every candidate side mesh is checked before it is returned. */
		INTERNAL,
		/** The caller checks the assembled mesh, so a per-segment check would repeat its work. Only valid for FAST. */
		DEFERRED
	}

	/** Explicit search budgets; no budget guarantees a complete search. */
	public static final class SearchOptions {
		/** Sixteen seams, 65,536 full-grid states, 32-cell half bands, 32 height segments, and 128 contour segments. */
		public static final SearchOptions DEFAULT = new SearchOptions(16, 65536, 32);
		/** Maximum seams (uniform phases for SMOOTH_RULED) sampled across canonicalized contour orders. */
		public final int maxSeams;
		/** Full fixed-seam DP is used only when (n+1)*(m+1) fits this threshold. */
		public final int fullGridCells;
		/** Half-width in the shorter contour; large grids try this width and twice it. */
		public final int bandWidth;
		/** Height subdivisions of each bilinear ruled patch; ignored by other modes. */
		public final int surfaceSegments;
		/** Uniform common-parameter sampling; adds at most count-1 knots per ring, 1 retains source knots only. */
		public final int contourSegments;
		public SearchOptions(int maxSeams, int fullGridCells, int bandWidth) {
			this(maxSeams, fullGridCells, bandWidth, 32, 128);
		}

		public SearchOptions(int maxSeams, int fullGridCells, int bandWidth, int surfaceSegments) {
			this(maxSeams, fullGridCells, bandWidth, surfaceSegments, 128);
		}

		public SearchOptions(int maxSeams, int fullGridCells, int bandWidth, int surfaceSegments, int contourSegments) {
			if (contourSegments < 1)
				throw new IllegalArgumentException("Contour segments must be positive");
			if (surfaceSegments < 1)
				throw new IllegalArgumentException("Surface segments must be positive");
			if (maxSeams < 1 || fullGridCells < 1 || bandWidth < 1 || bandWidth > (Integer.MAX_VALUE - 1) / 2)
				throw new IllegalArgumentException("Search budgets must be positive and band widths representable");
			this.maxSeams = maxSeams;
			this.fullGridCells = fullGridCells;
			this.bandWidth = bandWidth;
			this.surfaceSegments = surfaceSegments;
			this.contourSegments = contourSegments;
		}
	}

	/** Builds a validated boundary-preserving ribbon; defaults to smooth straight ruled correspondence. */
	public static CSG polygons(Polygon first, Polygon second) throws Throwable {
		return polygons(first, second, Mode.SMOOTH_RULED);
	}

	public static CSG polygons(Polygon first, Polygon second, Mode mode) throws Throwable {
		return polygons(first, second, mode, SearchOptions.DEFAULT);
	}

	/**
	 * Searches candidate paths, then checks their geometry independently.
	 * SMOOTH_RULED matches normalized arc length one-to-one, retaining every original
	 * corner in common refined rings. If no sampled phase has representable arc-length
	 * correspondence, short intervals receive a model-resolution parameter floor based
	 * on the smaller perimeter and are renormalized before checking the same phases.
	 * Only correspondence changes, never original vertex positions; already
	 * representable arc-length mappings remain unchanged.
	 * It ranks maxSeams uniform cyclic phases by their
	 * worst bilinear-patch corner-normal variation, then the exact integral of squared
	 * connector distance, and validates complete side meshes in score order.
	 * Opposing normalized knots within EPSILON/max(perimeters) share
	 * a parameter while retaining their exact original positions. No finite arc is
	 * collapsed. After phase ranking, contourSegments uniform parameters refine the
	 * paired edges without changing the correspondence or moving original corners.
	 * At most contourSegments-1 knots are added per ring; samples below model resolution
	 * are skipped on either profile. Each connector stays straight; surfaceSegments
	 * height bands approximate each resulting bilinear patch with maximum positional
	 * error |a0-a1-b0+b1|/(4*surfaceSegments). Defaults are 32 height segments and 128
	 * contour segments; these are relative tessellation controls, not an absolute
	 * accuracy or C1 smoothness promise.
	 * Original hard corners remain creases. Phase search is bounded, not globally optimal.
	 * Mapping costs O(maxSeams*(n+m)*log(n+m)); surface size is
	 * O(surfaceSegments*(n+m+contourSegments)).
	 * NEAREST_BOUNDARY projects original vertices onto the opposing boundary once;
	 * distance ties, endpoint snapping and deduplication use Plane.getEPSILON();
	 * nearest connections are accurate within this model tolerance. It adds at most
	 * n+m points total, shared by caps and sides, without moving original vertices.
	 * Candidates maximize distinct nearest-pair connectors before minimizing summed
	 * squared connector lengths. Incompatible nearest pairs are not forced; bounded
	 * seam/band search and geometric rejection preclude a global guarantee. If no DP
	 * candidate embeds, the collision-aware fallback retains the refined boundaries.
	 * No globally optimal embedded mesh or exhaustive search is promised; failure means
	 * no valid candidate was found within the selected budgets. Caps use PolygonUtil
	 * and indexing uses CSG's shared mesh construction. Equal counts always use
	 * Extrude.monotoneExtrude; optimized mode searches cyclic correspondences.
	 * Inputs must be simple planar contours strictly separated by each other's
	 * planes; touching and coplanar pairs cannot enclose a supported volume.
	 * For refined counts N=max(n,m), M=min(n,m), each DP uses O(N*M) states below the
	 * full-grid threshold, otherwise O(N*min(M,bandWidth)) states (constant
	 * factors include the doubled-band alternative). Collision validation is
	 * separate and can be quadratic in n+m. FAST ignores search budgets.
	 *
	 * @throws IllegalArgumentException for invalid contours or exhausted search
	 * @throws Throwable if shared triangulation or native measurement fails
	 */
	public static CSG polygons(Polygon first, Polygon second, Mode mode, SearchOptions options) throws Throwable {
		return polygons(first, second, mode, options, Validation.INTERNAL);
	}

	static CSG polygons(Polygon first, Polygon second, Mode mode, SearchOptions options, Validation validation)
			throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("loft.polygons mode=" + mode)) {
			Objects.requireNonNull(mode, "mode");
			Objects.requireNonNull(options, "options");
			Objects.requireNonNull(validation, "validation");
			Objects.requireNonNull(first, "first");
			Objects.requireNonNull(second, "second");
			// SMOOTH_RULED and NEAREST_BOUNDARY reject candidates by validating them, so they cannot defer.
			if (validation == Validation.DEFERRED && mode != Mode.FAST)
				throw new IllegalArgumentException("Deferred side validation requires FAST mode");
			try (LoftTiming.Scope contourTiming = LoftTiming.section("loft.validateContours")) {
				LoftGeometry.validateContour(first);
				LoftGeometry.validateContour(second);
			}
			double firstSide, secondSide;
			try (LoftTiming.Scope halfspaceTiming = LoftTiming.section("loft.halfspaces")) {
				firstSide = LoftGeometry.side(second, first);
				secondSide = LoftGeometry.side(first, second);
			}
			Polygon a, b;
			a = firstSide > 0 ? first.clone() : reverse(first);
			b = secondSide < 0 ? second.clone() : reverse(second);
			List<Polygon> sides;
			try (LoftTiming.Scope sideTiming = LoftTiming.section("loft.sideGeneration mode=" + mode)) {
				if (mode == Mode.SMOOTH_RULED) {
					LoftSmoothRuled ruled = new LoftSmoothRuled(a, b, options);
					a = ruled.first;
					b = ruled.second;
					sides = ruled.sides;
				} else if (mode == Mode.NEAREST_BOUNDARY) {
					LoftNearestBoundary refined = new LoftNearestBoundary(a, b);
					a = refined.first;
					b = refined.second;
					sides = LoftOptimized.sides(a, b, options, refined.preference);
				} else {
					sides = mode == Mode.FAST ? LoftGreedy.sides(a, b, validation) : LoftOptimized.sides(a, b, options);
				}
			}
			ArrayList<Polygon> faces = new ArrayList<>();
			try (LoftTiming.Scope capTiming = LoftTiming.section("loft.caps")) {
				faces.addAll(PolygonUtil.triangulatePolygon(a.flipped()));
				faces.addAll(PolygonUtil.triangulatePolygon(b.clone()));
			}
			faces.addAll(sides);
			// Strict opposing halfspaces separate cap interiors from every side triangle;
			CSG mesh;
			try (LoftTiming.Scope indexTiming = LoftTiming.section("loft.index faces=" + faces.size())) {
				mesh = new CSG().processPolygonsToTriangles(faces, CSG.VertexIndexing.EXACT);
			}
			LoftTopology.validateClosedEdges(mesh);
			CSGManifold3d manifold = CSG.getManifold();
			if (manifold != null)
				return measured(manifold, mesh);
			CSGManifold3d local = new CSGManifold3d();
			try {
				return measured(local, mesh);
			} finally {
				local.close();
			}
		}
	}

	static CSG measured(CSGManifold3d manifold, CSG mesh) throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("loft.nativeMeasurement")) {
			CSG result = manifold.calculateAreaAndSurfaceArea(mesh);
			if (!Double.isFinite(result.getVolume()) || result.getVolume() <= 0
					|| !Double.isFinite(result.getSurfaceArea()) || result.getSurfaceArea() <= 0)
				throw new IllegalArgumentException("Loft has no finite positive volume and area");
			// Measurement must not replace the validated boundary correspondence with native retriangulation;
			mesh.setVolume(result.getVolume());
			mesh.setSurfaceArea(result.getSurfaceArea());
			return mesh;
		}
	}

	private static Polygon reverse(Polygon polygon) throws ColinearPointsException {
		List<Vector3d> points = new ArrayList<>(polygon.getPoints());
		// Keep the first vertex as the correspondence anchor;
		Collections.reverse(points.subList(1, points.size()));
		return Polygon.fromPoints(points, polygon.getStorage());
	}

}
