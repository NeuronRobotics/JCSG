package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Vector3d;
import eu.mihosoft.vrl.v3d.Vertex;
import eu.mihosoft.vrl.v3d.Plane;
import java.math.BigDecimal;
import java.util.List;

/** Model-resolution coplanarity with exact-sign incidence; projected boundaries never inflate. */
final class TriangleIncidence {
	private static final double ROUND_OFF = Math.scalb(1.0, -53);

	private TriangleIncidence() {
	}

	static boolean crosses(List<Vertex> a, List<Vertex> b, List<Vector3d> shared) {
		Vector3d normal = pos(b.get(1)).minus(pos(b.get(0))).cross(pos(b.get(2)).minus(pos(b.get(0))));
		int axis = Math.abs(normal.x) >= Math.max(Math.abs(normal.y), Math.abs(normal.z))
				? 0
				: Math.abs(normal.y) >= Math.abs(normal.z) ? 1 : 2;
		// Preserve plane-resolution policy only when both entire faces occupy the same plane slab;
		boolean coplanar = onPlane(a, b) && onPlane(b, a);
		for (int i = 0; i < 3; i++) {
			Vector3d p = pos(a.get(i)), q = pos(a.get((i + 1) % 3));
			int dp = coplanar ? 0 : orient(pos(b.get(0)), pos(b.get(1)), pos(b.get(2)), p);
			int dq = coplanar ? 0 : orient(pos(b.get(0)), pos(b.get(1)), pos(b.get(2)), q);
			if (dp != 0 && dp == dq)
				continue;
			if (dp == 0 && inside(p, b, axis) && !allowed(p, shared))
				return true;
			if (dq == 0 && inside(q, b, axis) && !allowed(q, shared))
				return true;
			if (dp == 0 && dq == 0) {
				for (int j = 0; j < 3; j++) {
					Vector3d r = pos(b.get(j)), s = pos(b.get((j + 1) % 3));
					int pr = orient2(p, q, r, axis), ps = orient2(p, q, s, axis);
					int rp = orient2(r, s, p, axis), rq = orient2(r, s, q, axis);
					if (pr * ps < 0 && rp * rq < 0)
						return true;
					if (pr == 0 && between(p, r, q, axis) && !allowed(r, shared))
						return true;
					if (ps == 0 && between(p, s, q, axis) && !allowed(s, shared))
						return true;
				}
			} else if (dp != 0 && dq != 0) {
				int x = orient(p, q, pos(b.get(0)), pos(b.get(1)));
				int y = orient(p, q, pos(b.get(1)), pos(b.get(2)));
				int z = orient(p, q, pos(b.get(2)), pos(b.get(0)));
				if ((x >= 0 && y >= 0 && z >= 0) || (x <= 0 && y <= 0 && z <= 0))
					return true;
			}
		}
		return false;
	}

	private static boolean onPlane(List<Vertex> points, List<Vertex> plane) {
		Vector3d origin = pos(plane.get(0));
		Vector3d normal = pos(plane.get(1)).minus(origin).cross(pos(plane.get(2)).minus(origin)).normalized();
		for (Vertex vertex : points) {
			Vector3d p = pos(vertex);
			if (Math.abs(normal.dot(p.minus(origin))) > Plane.getEPSILON())
				return false;
		}
		return true;
	}

	private static Vector3d pos(Vertex vertex) {
		return vertex.pos;
	}

	private static boolean allowed(Vector3d p, List<Vector3d> shared) {
		for (Vector3d q : shared)
			if (same(p, q))
				return true;
		return shared.size() == 2 && collinearBetween(shared.get(0), p, shared.get(1));
	}

	private static boolean collinearBetween(Vector3d a, Vector3d p, Vector3d b) {
		for (int axis = 0; axis < 3; axis++) {
			if (orient2(a, p, b, axis) != 0 || !between(a, p, b, axis))
				return false;
		}
		return true;
	}

	static boolean same(Vector3d a, Vector3d b) {
		return a.x == b.x && a.y == b.y && a.z == b.z;
	}

	private static boolean inside(Vector3d p, List<Vertex> b, int axis) {
		int x = orient2(pos(b.get(0)), pos(b.get(1)), p, axis);
		int y = orient2(pos(b.get(1)), pos(b.get(2)), p, axis);
		int z = orient2(pos(b.get(2)), pos(b.get(0)), p, axis);
		return (x >= 0 && y >= 0 && z >= 0) || (x <= 0 && y <= 0 && z <= 0);
	}

	private static boolean between(Vector3d a, Vector3d p, Vector3d b, int axis) {
		for (int i = 1; i <= 2; i++) {
			double v = coordinate(p, (axis + i) % 3);
			if (v < Math.min(coordinate(a, (axis + i) % 3), coordinate(b, (axis + i) % 3))
					|| v > Math.max(coordinate(a, (axis + i) % 3), coordinate(b, (axis + i) % 3)))
				return false;
		}
		return true;
	}

	// Shewchuk orientation error bounds; uncertain signs use exact binary-coordinate arithmetic;
	private static int orient2(Vector3d a, Vector3d b, Vector3d c, int axis) {
		double ax = coordinate(a, (axis + 1) % 3), ay = coordinate(a, (axis + 2) % 3);
		double bx = coordinate(b, (axis + 1) % 3), by = coordinate(b, (axis + 2) % 3);
		double cx = coordinate(c, (axis + 1) % 3), cy = coordinate(c, (axis + 2) % 3);
		double left = (ax - cx) * (by - cy), right = (ay - cy) * (bx - cx);
		double det = left - right;
		double permanent = Math.abs(left) + Math.abs(right);
		double bound = (3 + 16 * ROUND_OFF) * ROUND_OFF * permanent;
		if (permanent >= Double.MIN_NORMAL / ROUND_OFF && Double.isFinite(det) && Math.abs(det) > bound)
			return det > 0 ? 1 : -1;
		return diff(ax, cx).multiply(diff(by, cy)).subtract(diff(ay, cy).multiply(diff(bx, cx))).signum();
	}

	private static double coordinate(Vector3d p, int axis) {
		return axis == 0 ? p.x : axis == 1 ? p.y : p.z;
	}

	private static int orient(Vector3d a, Vector3d b, Vector3d c, Vector3d d) {
		if (same(a, d) || same(b, d) || same(c, d))
			return 0;
		double adx = a.x - d.x, ady = a.y - d.y, adz = a.z - d.z;
		double bdx = b.x - d.x, bdy = b.y - d.y, bdz = b.z - d.z;
		double cdx = c.x - d.x, cdy = c.y - d.y, cdz = c.z - d.z;
		double bdxcdy = bdx * cdy, cdxbdy = cdx * bdy;
		double cdxady = cdx * ady, adxcdy = adx * cdy;
		double adxbdy = adx * bdy, bdxady = bdx * ady;
		double det = adz * (bdxcdy - cdxbdy) + bdz * (cdxady - adxcdy) + cdz * (adxbdy - bdxady);
		double permanent = (Math.abs(bdxcdy) + Math.abs(cdxbdy)) * Math.abs(adz)
				+ (Math.abs(cdxady) + Math.abs(adxcdy)) * Math.abs(bdz)
				+ (Math.abs(adxbdy) + Math.abs(bdxady)) * Math.abs(cdz);
		double bound = (7 + 56 * ROUND_OFF) * ROUND_OFF * permanent;
		if (permanent >= Double.MIN_NORMAL / ROUND_OFF && Double.isFinite(det) && Math.abs(det) > bound)
			return det > 0 ? 1 : -1;
		BigDecimal ax = diff(a.x, d.x), ay = diff(a.y, d.y), az = diff(a.z, d.z);
		BigDecimal bx = diff(b.x, d.x), by = diff(b.y, d.y), bz = diff(b.z, d.z);
		BigDecimal cx = diff(c.x, d.x), cy = diff(c.y, d.y), cz = diff(c.z, d.z);
		return ax.multiply(by.multiply(cz).subtract(bz.multiply(cy)))
				.subtract(ay.multiply(bx.multiply(cz).subtract(bz.multiply(cx))))
				.add(az.multiply(bx.multiply(cy).subtract(by.multiply(cx)))).signum();
	}

	private static BigDecimal diff(double a, double b) {
		return new BigDecimal(a).subtract(new BigDecimal(b));
	}
}
