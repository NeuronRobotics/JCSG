package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vertex;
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
		try (LoftTiming.Scope timing = LoftTiming.section("geometry.validateMesh faces=" + faces.size())) {
			MeshIndex index = new MeshIndex();
			for (Polygon face : faces) {
				if (!index.accepts(face))
					throw new IllegalArgumentException("Loft triangles intersect outside their shared edge or vertex");
				index.add(face);
			}
		}
	}

	static final class MeshIndex {
		private final Quadtree tree = new Quadtree();
		/** Thinnest dimension of the associated face list; fixed once it is known. */
		private int axis = -1;

		void add(Polygon polygon) {
			Face face = new Face(polygon.getVertices(), axis(polygon));
			tree.insert(face.bounds, face);
		}

		boolean accepts(Polygon polygon) {
			Face a = new Face(polygon.getVertices(), axis(polygon));
			for (Object candidate : tree.query(a.bounds)) {
				Face b = (Face) candidate;
				if (!a.bounds.intersects(b.bounds))
					continue;
				// Disjoint projected bounds already exclude most pairs; the thin-axis
				// slab test excludes the rest before any triangle math runs;
				if (a.maxZ + Plane.getEPSILON() < b.minZ || b.maxZ + Plane.getEPSILON() < a.minZ)
					continue;
				List<Vector3d> shared = new ArrayList<>();
				for (Vertex vertex : a.vertices)
					for (Vertex other : b.vertices)
						if (TriangleIncidence.same(vertex.pos, other.pos))
							shared.add(vertex.pos);
				if (shared.size() == 3 || TriangleIncidence.crosses(a.vertices, b.vertices, shared)
						|| TriangleIncidence.crosses(b.vertices, a.vertices, shared)) {
					return false;
				}
			}
			return true;
		}

		/** The list's thinnest axis; computed once from the first face and reused. */
		private int axis(Polygon polygon) {
			if (axis < 0)
				axis = projectionAxis(polygon.getPoints());
			return axis;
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

	private static final class Face {
		final List<Vertex> vertices;
		final Envelope bounds = new Envelope();
		double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;

		Face(List<Vertex> vertices, int axis) {
			this.vertices = vertices;
			if (vertices.size() != 3)
				throw new IllegalArgumentException("Loft requires triangle faces");
			for (Vertex vertex : vertices) {
				Vector3d p = vertex.pos;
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

	}
}
