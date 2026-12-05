package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

import java.util.ArrayList;
import java.util.List;

import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.index.quadtree.Quadtree;

/** Geometric validation independent of native mesh repair. */
final class LoftGeometry {
	private static final GeometryFactory FACTORY = new GeometryFactory();

	private LoftGeometry() {
	}

	static void validateContour(Polygon polygon) {
		List<Vector3d> points = polygon.getPoints();
		if (points.size() < 3)
			throw new IllegalArgumentException("A contour requires at least three vertices");
		Vector3d normal = polygon.getPlane().getNormal();
		Vector3d origin = points.get(0);
		for (int i = 0; i < points.size(); i++) {
			Vector3d p = points.get(i);
			if (!Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z)
					|| Math.abs(normal.dot(p.minus(origin))) > Plane.getEPSILON()
					|| p.minus(points.get((i + 1) % points.size())).magnitude() <= Plane.getEPSILON())
				throw new IllegalArgumentException("Contour must be finite, planar and have distinct vertices");
		}
		Geometry shape = new Projection(polygon).shape;
		if (!shape.isValid() || shape.getArea() <= Plane.getEPSILON() * Plane.getEPSILON())
			throw new IllegalArgumentException("Contour must be simple and have positive area");
	}

	static double side(Polygon contour, Polygon plane) {
		Vector3d normal = plane.getPlane().getNormal(), origin = plane.getPoints().get(0);
		double side = normal.dot(contour.getPoints().get(0).minus(origin));
		for (Vector3d p : contour.getPoints()) {
			double distance = normal.dot(p.minus(origin));
			if (Math.abs(distance) <= Plane.getEPSILON() || (distance > 0) != (side > 0))
				throw new IllegalArgumentException("Contours touch, are coplanar, or a plane intersects a boundary");
		}
		return side;
	}

	static void validateMesh(List<Polygon> faces) {
		MeshIndex index = new MeshIndex(faces);
		for (Polygon face : faces) {
			if (!index.accepts(face))
				throw new IllegalArgumentException("Loft triangles intersect outside their shared edge or vertex");
			index.add(face);
		}
	}

	static final class MeshIndex {
		private final Quadtree tree = new Quadtree();
		private final int axis;

		MeshIndex(List<Polygon> faces) {
			List<Vector3d> points = new ArrayList<>();
			for (Polygon face : faces)
				points.addAll(face.getPoints());
			axis = projectionAxis(points);
		}

		void add(Polygon polygon) {
			Face face = new Face(polygon, axis);
			tree.insert(face.bounds, face);
		}

		boolean accepts(Polygon polygon) {
			Face a = new Face(polygon, axis);
			for (Object candidate : tree.query(a.bounds)) {
				Face b = (Face) candidate;
				if (!a.bounds.intersects(b.bounds) || a.maxZ + Plane.getEPSILON() < b.minZ
						|| b.maxZ + Plane.getEPSILON() < a.minZ)
					continue;
				List<Vector3d> shared = new ArrayList<>();
				for (Vector3d p : a.points)
					for (Vector3d q : b.points)
						if (p.minus(q).magnitude() <= Plane.getEPSILON())
							shared.add(p);
				if (shared.size() == 3 || crosses(a, b, shared) || crosses(b, a, shared)) {
					return false;
				}
			}
			return true;
		}
	}

	static int projectionAxis(List<Vector3d> points) {
		double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
		double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
		for (Vector3d point : points)
			for (int axis = 0; axis < 3; axis++) {
				min[axis] = Math.min(min[axis], coordinate(point, axis));
				max[axis] = Math.max(max[axis], coordinate(point, axis));
			}
		int result = 0;
		for (int axis = 1; axis < 3; axis++)
			if (max[axis] - min[axis] < max[result] - min[result])
				result = axis;
		return result;
	}

	static double coordinate(Vector3d point, int axis) {
		return axis == 0 ? point.x : axis == 1 ? point.y : point.z;
	}

	private static boolean crosses(Face a, Face b, List<Vector3d> shared) {
		double eps = Plane.getEPSILON();
		for (int i = 0; i < 3; i++) {
			Vector3d p = a.points.get(i), q = a.points.get((i + 1) % 3);
			double dp = b.normal.dot(p.minus(b.points.get(0)));
			double dq = b.normal.dot(q.minus(b.points.get(0)));
			if (Math.abs(dp) <= eps && Math.abs(dq) <= eps) {
				Geometry edge = FACTORY
						.createLineString(new Coordinate[]{b.projection.project(p), b.projection.project(q)});
				Geometry intersection = edge.intersection(b.projection.shape);
				for (Coordinate c : intersection.getCoordinates()) {
					Vector3d point = b.projection.lift(c);
					if (!allowed(point, shared))
						return true;
				}
			} else if (!((dp > eps && dq > eps) || (dp < -eps && dq < -eps))) {
				double t = dp / (dp - dq);
				t = Math.max(0, Math.min(1, t));
				Vector3d point = p.plus(q.minus(p).times(t));
				Geometry projected = FACTORY.createPoint(b.projection.project(point));
				if (b.projection.shape.distance(projected) <= eps && !allowed(point, shared))
					return true;
			}
		}
		return false;
	}

	private static boolean allowed(Vector3d point, List<Vector3d> shared) {
		if (shared.isEmpty())
			return false;
		Vector3d p = shared.get(0);
		if (shared.size() == 1)
			return point.minus(p).magnitude() <= Plane.getEPSILON();
		Vector3d edge = shared.get(1).minus(p);
		double t = Math.max(0, Math.min(1, point.minus(p).dot(edge) / edge.dot(edge)));
		return point.minus(p.plus(edge.times(t))).magnitude() <= Plane.getEPSILON();
	}

	private static final class Face {
		final List<Vector3d> points;
		final Vector3d normal;
		final Projection projection;
		final Envelope bounds = new Envelope();
		double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;

		Face(Polygon polygon, int axis) {
			points = polygon.getPoints();
			if (points.size() != 3)
				throw new IllegalArgumentException("Loft requires triangle faces");
			normal = polygon.getPlane().getNormal();
			projection = new Projection(polygon);
			for (Vector3d p : points) {
				bounds.expandToInclude(coordinate(p, (axis + 1) % 3), coordinate(p, (axis + 2) % 3));
				minZ = Math.min(minZ, coordinate(p, axis));
				maxZ = Math.max(maxZ, coordinate(p, axis));
			}
			bounds.expandBy(Plane.getEPSILON());
		}
	}

	private static final class Projection {
		final Vector3d origin, u, v;
		final Geometry shape;

		Projection(Polygon polygon) {
			List<Vector3d> points = polygon.getPoints();
			origin = points.get(0);
			u = points.get(1).minus(origin).normalized();
			v = polygon.getPlane().getNormal().cross(u).normalized();
			Coordinate[] ring = new Coordinate[points.size() + 1];
			for (int i = 0; i < points.size(); i++)
				ring[i] = project(points.get(i));
			ring[points.size()] = ring[0].copy();
			shape = FACTORY.createPolygon(ring);
		}

		Coordinate project(Vector3d p) {
			Vector3d d = p.minus(origin);
			return new Coordinate(d.dot(u), d.dot(v));
		}

		Vector3d lift(Coordinate p) {
			return origin.plus(u.times(p.x)).plus(v.times(p.y));
		}
	}
}
