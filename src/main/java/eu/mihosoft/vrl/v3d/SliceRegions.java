package eu.mihosoft.vrl.v3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.locationtech.jts.algorithm.Orientation;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.operation.buffer.BufferOp;
import org.locationtech.jts.operation.buffer.BufferParameters;

/** Planar Boolean operations on native slice contours; CCW solids, CW holes. */
public final class SliceRegions {
	private static final GeometryFactory FACTORY = new GeometryFactory();

	private SliceRegions() {
	}

	/** Removes the expanded outside material footprint from the inside footprint. */
	public static List<Polygon> exposed(List<Polygon> inside, List<Polygon> outside, double clearance)
			throws ColinearPointsException {
		if (!Double.isFinite(clearance) || clearance < 0)
			throw new IllegalArgumentException("Clearance must be finite and nonnegative");
		Geometry material = region(inside);
		Geometry cutter = region(outside);
		if (!cutter.isEmpty() && clearance > 0) {
			BufferParameters parameters = new BufferParameters();
			parameters.setJoinStyle(BufferParameters.JOIN_MITRE);
			cutter = BufferOp.bufferOp(cutter, clearance, parameters);
		}
		Geometry exposed = material.difference(cutter);
		List<Polygon> result = new ArrayList<>();
		for (int i = 0; i < exposed.getNumGeometries(); i++) {
			Geometry component = exposed.getGeometryN(i);
			if (!(component instanceof org.locationtech.jts.geom.Polygon))
				continue;
			org.locationtech.jts.geom.Polygon polygon = (org.locationtech.jts.geom.Polygon) component;
			if (polygon.isEmpty())
				continue;
			result.add(contour(polygon.getExteriorRing(), true));
			for (int h = 0; h < polygon.getNumInteriorRing(); h++)
				result.add(contour(polygon.getInteriorRingN(h), false));
		}
		return result;
	}

	private static Geometry region(List<Polygon> contours) {
		List<org.locationtech.jts.geom.Polygon> rings = new ArrayList<>();
		for (Polygon contour : contours) {
			List<Vector3d> points = contour.getPoints();
			Coordinate[] coordinates = new Coordinate[points.size() + 1];
			for (int i = 0; i < points.size(); i++)
				coordinates[i] = new Coordinate(points.get(i).x, points.get(i).y);
			coordinates[points.size()] = new Coordinate(coordinates[0]);
			rings.add(FACTORY.createPolygon(coordinates));
		}
		// Containing rings precede their holes and islands; orientation supplies material membership;
		rings.sort(Comparator.comparingDouble(org.locationtech.jts.geom.Polygon::getArea).reversed());
		Geometry result = FACTORY.createPolygon();
		for (org.locationtech.jts.geom.Polygon ring : rings)
			result = Orientation.isCCW(ring.getCoordinates()) ? result.union(ring) : result.difference(ring);
		return result;
	}

	private static Polygon contour(LineString ring, boolean counterClockwise) throws ColinearPointsException {
		Coordinate[] coordinates = ring.getCoordinates();
		List<Vector3d> points = new ArrayList<>();
		for (int i = 0; i < coordinates.length - 1; i++)
			points.add(new Vector3d(coordinates[i].x, coordinates[i].y, 0));
		if (Orientation.isCCW(coordinates) != counterClockwise)
			Collections.reverse(points);
		return Polygon.fromPoints(points);
	}
}
