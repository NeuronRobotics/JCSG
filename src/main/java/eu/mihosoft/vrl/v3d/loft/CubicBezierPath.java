package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import javax.vecmath.Matrix4d;

/** Adaptive arc-length integration and discrete rotation-minimizing frames. */
final class CubicBezierPath {
	private final Vector3d p, q, r, s, a, b, c;
	private final List<double[]> table = new ArrayList<>();
	final double length;
	private final double tolerance;

	CubicBezierPath(Vector3d p, Vector3d q, Vector3d r, Vector3d s) {
		try (LoftTiming.Scope timing = LoftTiming.section("path.construct")) {
			this.p = Objects.requireNonNull(p, "start").clone();
			this.q = Objects.requireNonNull(q, "control1").clone();
			this.r = Objects.requireNonNull(r, "control2").clone();
			this.s = Objects.requireNonNull(s, "end").clone();
			for (Vector3d v : Arrays.asList(p, q, r, s))
				if (!Double.isFinite(v.x) || !Double.isFinite(v.y) || !Double.isFinite(v.z))
					throw new IllegalArgumentException("Bezier controls must be finite");
			c = q.minus(p).times(3);
			b = r.minus(q).minus(q.minus(p)).times(6);
			a = s.minus(r).minus(r.minus(q).times(2)).plus(q.minus(p)).times(3);
			double scale = q.minus(p).magnitude() + r.minus(q).magnitude() + s.minus(r).magnitude();
			if (!(scale > Plane.getEPSILON()) || !Double.isFinite(scale))
				throw new IllegalArgumentException("Bezier path has zero or unrepresentable length");
			tolerance = scale * 1e-10;
			// Every interior stationary point is a root of each derivative component;
			int axis = 0;
			for (int i = 1; i < 3; i++)
				if (Math.abs(component(a, i)) + Math.abs(component(b, i)) + Math.abs(component(c, i)) > Math
						.abs(component(a, axis)) + Math.abs(component(b, axis)) + Math.abs(component(c, axis)))
					axis = i;
			double aa = component(a, axis), bb = component(b, axis), cc = component(c, axis);
			if (aa == 0) {
				if (bb != 0)
					checkStationary(-cc / bb, scale);
			} else {
				double d = bb * bb - 4 * aa * cc;
				if (d >= 0) {
					double root = -0.5 * (bb + Math.copySign(Math.sqrt(d), bb));
					checkStationary(root / aa, scale);
					if (root != 0)
						checkStationary(cc / root, scale);
				}
			}
			try (LoftTiming.Scope arcTiming = LoftTiming.section("path.arcLength")) {
				integrate(0, 1, tolerance, true);
				double total = 0;
				for (double[] cell : table) {
					total += cell[1];
					cell[1] = total;
				}
				length = total;
			}
		}
	}

	private static double component(Vector3d v, int i) {
		return i == 0 ? v.x : i == 1 ? v.y : v.z;
	}

	private void checkStationary(double t, double scale) {
		if (t > 0 && t < 1 && derivative(t).magnitude() <= scale * 1e-12)
			throw new IllegalArgumentException("Bezier path has an interior stationary point/cusp");
	}

	Vector3d point(double t) {
		double u = 1 - t;
		return p.times(u * u * u).plus(q.times(3 * u * u * t)).plus(r.times(3 * u * t * t)).plus(s.times(t * t * t));
	}

	private Vector3d derivative(double t) {
		return a.times(t * t).plus(b.times(t)).plus(c);
	}

	Vector3d tangent(double t) {
		Vector3d v = t == 0 ? q.minus(p) : t == 1 ? s.minus(r) : derivative(t);
		if (v.magnitude() == 0 && t == 0) {
			v = r.minus(p);
			if (v.magnitude() == 0)
				v = s.minus(p);
		}
		if (v.magnitude() == 0 && t == 1) {
			v = s.minus(q);
			if (v.magnitude() == 0)
				v = s.minus(p);
		}
		if (!(v.magnitude() > 0))
			throw new IllegalArgumentException("Undefined Bezier tangent");
		return v.normalized();
	}

	private double speed(double t) {
		return derivative(t).magnitude();
	}

	private double integrate(double lo, double hi, double tol, boolean record) {
		double mid = (lo + hi) / 2, l = (lo + mid) / 2, r = (mid + hi) / 2;
		if (l == lo || r == hi)
			throw new IllegalArgumentException("Arc integration exceeds floating-point resolution");
		double f0 = speed(lo), fm = speed(mid), f1 = speed(hi);
		double coarse = (hi - lo) * (f0 + 4 * fm + f1) / 6;
		double fine = (hi - lo) * (f0 + 4 * speed(l) + 2 * fm + 4 * speed(r) + f1) / 12;
		if (Math.abs(fine - coarse) <= 15 * tol) {
			double value = fine + (fine - coarse) / 15;
			if (record)
				table.add(new double[]{hi, value});
			return value;
		}
		return integrate(lo, mid, tol / 2, record) + integrate(mid, hi, tol / 2, record);
	}

	double parameter(double distance) {
		if (distance <= 0)
			return 0;
		if (distance >= length)
			return 1;
		double lo = 0, base = 0, hi = 1;
		for (double[] cell : table) {
			if (cell[1] >= distance) {
				hi = cell[0];
				break;
			}
			lo = cell[0];
			base = cell[1];
		}
		double origin = lo;
		while (true) {
			double t = (lo + hi) / 2;
			if (t == lo || t == hi)
				return t;
			double error = base + integrate(origin, t, tolerance / 8, false) - distance;
			if (Math.abs(error) <= tolerance)
				return t;
			if (error < 0)
				lo = t;
			else
				hi = t;
		}
	}

	static Vector3d transport(Vector3d x, Vector3d from, Vector3d to) {
		double dot = from.dot(to);
		if (dot <= -1 + 1e-12)
			throw new IllegalArgumentException(
					"Antiparallel station tangents cannot define a unique transport frame; increase section count");
		Vector3d v = from.cross(to);
		Vector3d result = x.plus(v.cross(x)).plus(v.cross(v.cross(x)).times(1 / (1 + dot)));
		return result.minus(to.times(result.dot(to))).normalized();
	}

	static Transform frame(Vector3d x, Vector3d z, Vector3d origin) {
		Vector3d y = z.cross(x).normalized();
		return new Transform(
				new Matrix4d(x.x, y.x, z.x, origin.x, x.y, y.y, z.y, origin.y, x.z, y.z, z.z, origin.z, 0, 0, 0, 1));
	}

	static Vector3d initialX(Vector3d z) {
		if (z.z <= -1 + 1e-12)
			return new Vector3d(1, 0, 0).minus(z.times(z.x)).normalized();
		return transport(new Vector3d(1, 0, 0), new Vector3d(0, 0, 1), z);
	}
}
