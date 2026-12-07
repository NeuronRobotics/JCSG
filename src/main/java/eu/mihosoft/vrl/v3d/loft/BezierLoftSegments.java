package eu.mihosoft.vrl.v3d.loft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import eu.mihosoft.vrl.v3d.Polygon;

/**
 * Memoized straight segments between two stations of one loft.
 * A segment is a pure function of its two profiles, and pruning retries rebuild the
 * same station pairs repeatedly, so each pair is lofted once per loft instance.
 */
final class BezierLoftSegments {
	private final List<Polygon> world;
	private final Map<Long, List<Polygon>> cache = new HashMap<>();

	BezierLoftSegments(List<Polygon> world) {
		this.world = world;
	}

	/** The station profile used to decide which segment faces are retained. */
	Polygon profile(int station) {
		return world.get(station);
	}

	/**
	 * Triangle faces of the segment joining two stations, including both profile caps.
	 * The polygons are shared between attempts: convex triangulation returns existing
	 * triangles unchanged, so no consumer rewrites a cached face. Only the list is copied.
	 */
	List<Polygon> faces(int from, int to) throws Throwable {
		long key = ((long) from << 32) | (to & 0xffffffffL);
		List<Polygon> cached = cache.get(key);
		if (cached == null) {
			// The merged mesh is validated once by the assembler, so per-segment side validation would repeat it.
			cached = Collections
					.unmodifiableList(
							new ArrayList<>(Loft
									.polygons(world.get(from), world.get(to), Loft.Mode.FAST,
											Loft.SearchOptions.DEFAULT, Loft.Validation.DEFERRED)
									.generatePolygonsFromMesh()));
			cache.put(key, cached);
		}
		return new ArrayList<>(cached);
	}
}
