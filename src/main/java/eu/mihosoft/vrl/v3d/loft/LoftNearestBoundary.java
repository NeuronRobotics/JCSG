package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.ToIntBiFunction;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.index.strtree.STRtree;
import org.locationtech.jts.index.strtree.ItemDistance;

/** One-pass boundary refinement; only original vertices generate projections. */
final class LoftNearestBoundary {
	private static final Comparator<Vector3d> ORDER = Comparator.comparingDouble((Vector3d p) -> p.x)
			.thenComparingDouble(p -> p.y).thenComparingDouble(p -> p.z);
	final Polygon first, second;
	// Exact ordered keys avoid Vector3d's tolerance-based equality and exact hash mismatch;
	private final Map<Vector3d, Set<Vector3d>> anchors = new TreeMap<>(ORDER);
	final ToIntBiFunction<Vector3d, Vector3d> preference = (a, b) -> {
		Set<Vector3d> targets = anchors.get(a);
		return targets != null && targets.contains(b) ? 1 : 0;
	};

	LoftNearestBoundary(Polygon a, Polygon b) throws ColinearPointsException {
		first = refine(a, b.getPoints());
		second = refine(b, a.getPoints());
	}

	private void anchor(Vector3d a, Vector3d b) {
		anchors.computeIfAbsent(a, ignored -> new TreeSet<>(ORDER)).add(b);
		anchors.computeIfAbsent(b, ignored -> new TreeSet<>(ORDER)).add(a);
	}

	private Polygon refine(Polygon target, List<Vector3d> sources) throws ColinearPointsException {
		List<Vector3d> points = target.getPoints();
		Vector3d origin = points.get(0), u = points.get(1).minus(origin).normalized();
		Vector3d v = target.getPlane().getNormal().cross(u).normalized();
		// Plane-local distances omit the constant normal separation and keep tree pruning effective;
		STRtree tree = new STRtree();
		List<Segment> segments = new ArrayList<>();
		for (int i = 0; i < points.size(); i++) {
			Segment edge = new Segment(points.get(i), points.get((i + 1) % points.size()), origin, u, v);
			segments.add(edge);
			tree.insert(edge.bounds, edge);
		}
		tree.build();
		ItemDistance distance = (x, y) -> {
			Object a = x.getItem(), b = y.getItem();
			Segment edge = (Segment) (a instanceof Segment ? a : b);
			Query query = (Query) (a instanceof Query ? a : b);
			return edge.distance(query);
		};
		for (Vector3d source : sources) {
			Vector3d delta = source.minus(origin);
			Query query = new Query(delta.dot(u), delta.dot(v));
			Envelope box = new Envelope(query.x, query.x, query.y, query.y);
			Segment best = (Segment) tree.nearestNeighbour(box, query, distance);
			double radius = best.distance(query);
			box.expandBy(radius + Plane.getEPSILON());
			// Fix the minimum before resolving tolerance ties; never chain near-equal distances;
			for (Object item : tree.query(box)) {
				Segment candidate = (Segment) item;
				double d = candidate.distance(query);
				if (d <= radius + Plane.getEPSILON()
						&& ORDER.compare(candidate.project(source), best.project(source)) < 0) {
					best = candidate;
				}
			}
			Vector3d projection = best.project(source);
			best.insertions.add(new Insertion(source, projection, best.parameter(projection)));
		}
		List<Vector3d> refined = new ArrayList<>();
		for (Segment edge : segments) {
			refined.add(edge.a);
			edge.insertions.sort(Comparator.comparingDouble(p -> p.t));
			Vector3d previous = edge.a;
			for (Insertion insertion : edge.insertions) {
				Vector3d p = insertion.point;
				if (p.minus(edge.b).magnitude() <= Plane.getEPSILON())
					p = edge.b;
				else if (p.minus(previous).magnitude() <= Plane.getEPSILON())
					p = previous;
				else {
					refined.add(p);
					previous = p;
				}
				anchor(insertion.source, p);
			}
		}
		return Polygon.fromPoints(refined, target.getStorage());
	}

	private static final class Query {
		final double x, y;
		Query(double x, double y) {
			this.x = x;
			this.y = y;
		}
	}
	private static final class Insertion {
		final Vector3d source, point;
		final double t;
		Insertion(Vector3d source, Vector3d point, double t) {
			this.source = source;
			this.point = point;
			this.t = t;
		}
	}
	private static final class Segment {
		final Vector3d a, b, d;
		final double lengthSquared, ax, ay, dx, dy;
		final Envelope bounds;
		final List<Insertion> insertions = new ArrayList<>();
		Segment(Vector3d a, Vector3d b, Vector3d origin, Vector3d u, Vector3d v) {
			this.a = a;
			this.b = b;
			d = b.minus(a);
			lengthSquared = d.dot(d);
			if (!Double.isFinite(lengthSquared) || lengthSquared <= 0)
				throw new IllegalArgumentException("Nonfinite or degenerate boundary segment");
			Vector3d relative = a.minus(origin);
			ax = relative.dot(u);
			ay = relative.dot(v);
			dx = d.dot(u);
			dy = d.dot(v);
			bounds = new Envelope(ax, ax + dx, ay, ay + dy);
		}

		double parameter(Vector3d p) {
			return Math.max(0, Math.min(1, p.minus(a).dot(d) / lengthSquared));
		}

		Vector3d project(Vector3d p) {
			double t = parameter(p);
			return t == 0 ? a : t == 1 ? b : a.plus(d.times(t));
		}

		double distance(Query p) {
			double t = Math.max(0, Math.min(1, ((p.x - ax) * dx + (p.y - ay) * dy) / (dx * dx + dy * dy)));
			return Math.hypot(p.x - ax - t * dx, p.y - ay - t * dy);
		}
	}
}
