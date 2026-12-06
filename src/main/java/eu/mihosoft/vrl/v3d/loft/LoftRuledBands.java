package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.PropertyStorage;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Triangulates ruled rows while retaining correspondence through vertex normalization. */
final class LoftRuledBands {
	private LoftRuledBands() {
	}

	static List<Polygon> build(Polygon a, Polygon b, int segments) throws ColinearPointsException {
		List<Vector3d> start = a.getPoints(), end = b.getPoints();
		if (start.size() != end.size())
			throw new IllegalArgumentException("Ruled bands require equal vertex counts");
		if (segments < 1)
			throw new IllegalArgumentException("Surface segments must be positive");
		List<Polygon> result = new ArrayList<>();
		List<Vector3d> previous = start;
		for (int row = 1; row <= segments; row++) {
			List<Vector3d> next;
			if (row == segments) {
				next = end;
			} else {
				List<Vector3d> points = new ArrayList<>();
				for (int i = 0; i < start.size(); i++) {
					Vector3d p = start.get(i), q = end.get(i);
					points.add(p.plus(q.minus(p).times((double) row / segments)));
				}
				next = normalizedCorrespondence(points, a.getStorage());
			}
			for (int i = 0; i < start.size(); i++) {
				int j = (i + 1) % start.size();
				if (previous.get(i) != previous.get(j))
					result.add(Polygon.fromPoints(Arrays.asList(previous.get(j), next.get(i), previous.get(i)),
							a.getStorage()));
				if (next.get(i) != next.get(j))
					result.add(Polygon.fromPoints(Arrays.asList(previous.get(j), next.get(j), next.get(i)),
							a.getStorage()));
			}
			previous = next;
		}
		return result;
	}

	private static List<Vector3d> normalizedCorrespondence(List<Vector3d> points, PropertyStorage storage)
			throws ColinearPointsException {
		List<Vector3d> retained = Polygon.fromPoints(points, storage).getPoints();
		List<Vector3d> correspondence = new ArrayList<>();
		for (Vector3d point : points)
			correspondence.add(representative(point, retained));
		return correspondence;
	}

	private static Vector3d representative(Vector3d point, List<Vector3d> retained) {
		// Match Polygon's first retained representative; keep every original index;
		for (Vector3d candidate : retained)
			if (point.test(candidate, Plane.getEPSILON()))
				return candidate;
		throw new IllegalArgumentException("Normalized ruled vertex has no representative");
	}
}
