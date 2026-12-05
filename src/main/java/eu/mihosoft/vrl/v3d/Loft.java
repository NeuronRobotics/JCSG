package eu.mihosoft.vrl.v3d;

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

	/** Correspondence policy; optimized searches candidates, fast retains index/greedy correspondence. */
	public enum Mode {
		OPTIMIZED, FAST
	}

	/** Explicit search budgets; no budget guarantees a complete search. */
	public static final class SearchOptions {
		/** Sixteen seams, at most 65,536 full-grid states, and 32-cell half bands. */
		public static final SearchOptions DEFAULT = new SearchOptions(16, 65536, 32);
		/** Maximum nearest-point seams sampled across canonicalized contour orders. */
		public final int maxSeams;
		/** Full fixed-seam DP is used only when (n+1)*(m+1) fits this threshold. */
		public final int fullGridCells;
		/** Half-width in the shorter contour; large grids try this width and twice it. */
		public final int bandWidth;
		public SearchOptions(int maxSeams, int fullGridCells, int bandWidth) {
			if (maxSeams < 1 || fullGridCells < 1 || bandWidth < 1 || bandWidth > (Integer.MAX_VALUE - 1) / 2)
				throw new IllegalArgumentException("Search budgets must be positive and band widths representable");
			this.maxSeams = maxSeams;
			this.fullGridCells = fullGridCells;
			this.bandWidth = bandWidth;
		}
	}

	/** Builds a validated original-vertex ribbon; defaults to optimized correspondence. */
	public static CSG polygons(Polygon first, Polygon second) throws Throwable {
		return polygons(first, second, Mode.OPTIMIZED);
	}

	public static CSG polygons(Polygon first, Polygon second, Mode mode) throws Throwable {
		return polygons(first, second, mode, SearchOptions.DEFAULT);
	}

	/**
	 * Searches additive-cost candidate paths, then checks their geometry independently.
	 * No globally optimal embedded mesh or exhaustive search is promised; failure means
	 * no valid candidate was found within the selected budgets. Caps use PolygonUtil
	 * and indexing uses CSG's shared mesh construction. Equal counts always use
	 * Extrude.monotoneExtrude; optimized mode searches cyclic correspondences.
	 * Inputs must be simple planar contours strictly separated by each other's
	 * planes; touching and coplanar pairs cannot enclose a supported volume.
	 * For N=max(n,m), M=min(n,m), each DP uses O(N*M) states below the
	 * full-grid threshold, otherwise O(N*min(M,bandWidth)) states (constant
	 * factors include the doubled-band alternative). Collision validation is
	 * separate and can be quadratic in n+m. FAST ignores search budgets.
	 *
	 * @throws IllegalArgumentException for invalid contours or exhausted search
	 * @throws Throwable if shared triangulation or native measurement fails
	 */
	public static CSG polygons(Polygon first, Polygon second, Mode mode, SearchOptions options) throws Throwable {
		Objects.requireNonNull(mode, "mode");
		Objects.requireNonNull(options, "options");
		Objects.requireNonNull(first, "first");
		Objects.requireNonNull(second, "second");
		LoftGeometry.validateContour(first);
		LoftGeometry.validateContour(second);
		double firstSide = LoftGeometry.side(second, first);
		double secondSide = LoftGeometry.side(first, second);
		Polygon a = firstSide > 0 ? first.clone() : reverse(first);
		Polygon b = secondSide < 0 ? second.clone() : reverse(second);
		ArrayList<Polygon> faces = new ArrayList<>();
		faces.addAll(PolygonUtil.triangulatePolygon(a.flipped()));
		faces.addAll(PolygonUtil.triangulatePolygon(b.clone()));
		faces.addAll(mode == Mode.FAST ? LoftGreedy.sides(a, b) : LoftOptimized.sides(a, b, options));
		// Strict opposing halfspaces separate cap interiors from every side triangle;
		CSG mesh = new CSG().processPolygonsToTriangles(faces, CSG.VertexIndexing.EXACT);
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

	private static CSG measured(CSGManifold3d manifold, CSG mesh) throws Throwable {
		CSG result = manifold.calculateAreaAndSurfaceArea(mesh);
		if (!Double.isFinite(result.getVolume()) || result.getVolume() <= 0 || !Double.isFinite(result.getSurfaceArea())
				|| result.getSurfaceArea() <= 0)
			throw new IllegalArgumentException("Loft has no finite positive volume and area");
		return result;
	}

	private static Polygon reverse(Polygon polygon) throws ColinearPointsException {
		List<Vector3d> points = new ArrayList<>(polygon.getPoints());
		// Keep the first vertex as the correspondence anchor;
		Collections.reverse(points.subList(1, points.size()));
		return Polygon.fromPoints(points, polygon.getStorage());
	}

}
