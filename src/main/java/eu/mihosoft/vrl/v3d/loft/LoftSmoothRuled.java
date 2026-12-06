package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Order-preserving arc-length correspondence and piecewise-linear straight ruled sides.
 * Sub-resolution parameter intervals are expanded without moving original profile vertices.
 */
final class LoftSmoothRuled {
	final Polygon first;
	final Polygon second;
	final List<Polygon> sides;

	LoftSmoothRuled(Polygon a, Polygon b, Loft.SearchOptions options) throws ColinearPointsException {
		try (LoftTiming.Scope timing = LoftTiming
				.section("smooth.construct points=" + a.getVertices().size() + "," + b.getVertices().size())) {
			Boundary aa = new Boundary(a.getPoints()), bb = new Boundary(b.getPoints());
			List<Mapping> candidates = new ArrayList<>();
			IllegalArgumentException failure = new IllegalArgumentException(
					"No valid smooth ruled phase within search budget");
			collectMappings(aa, bb, options.maxSeams, candidates, failure);
			if (candidates.isEmpty()) {
				double smallerPerimeter = Math.min(aa.length, bb.length);
				LoftBoundaryParameters.resolve(aa.knots, smallerPerimeter);
				LoftBoundaryParameters.resolve(bb.knots, smallerPerimeter);
				collectMappings(aa, bb, options.maxSeams, candidates, failure);
			}
			try (LoftTiming.Scope rankTiming = LoftTiming.section("smooth.rank candidates=" + candidates.size())) {
				Collections.sort(candidates,
						Comparator.comparingDouble((Mapping candidate) -> candidate.normalVariation)
								.thenComparingDouble(candidate -> candidate.score));
			}
			int attempt = 0;
			for (Mapping mapping : candidates) {
				Polygon start, end;
				List<Polygon> mesh;
				try (LoftTiming.Scope candidateTiming = LoftTiming
						.section("smooth.validationAttempt index=" + attempt++)) {
					Mapping refined = mapping.refine(options.contourSegments);
					start = correspondencePolygon(refined.a, a);
					end = correspondencePolygon(refined.b, b);
					try (LoftTiming.Scope bandTiming = LoftTiming.section("smooth.candidateBands points="
							+ start.getVertices().size() + " segments=" + options.surfaceSegments)) {
						mesh = bands(start, end, options.surfaceSegments);
					}
					LoftGeometry.validateMesh(mesh);
				} catch (IllegalArgumentException | ColinearPointsException rejected) {
					failure.addSuppressed(rejected);
					continue;
				}
				first = start;
				second = end;
				sides = mesh;
				return;
			}
			throw failure;
		}
	}

	private static void collectMappings(Boundary first, Boundary second, int phases, List<Mapping> candidates,
			IllegalArgumentException failure) {
		try (LoftTiming.Scope timing = LoftTiming.section("smooth.phaseCollect phases=" + phases)) {
			for (int i = 0; i < phases; i++) {
				try {
					candidates.add(new Mapping(first, second, (double) i / phases));
				} catch (IllegalArgumentException rejected) {
					failure.addSuppressed(rejected);
				}
			}
		}
	}

	static List<Polygon> bands(Polygon a, Polygon b, int segments) throws ColinearPointsException {
		return LoftRuledBands.build(a, b, segments);
	}

	private static Polygon correspondencePolygon(List<Vector3d> points, Polygon source) throws ColinearPointsException {
		Polygon polygon = Polygon.fromPoints(points, source.getStorage());
		// Polygon normalization must not remove indices from a paired contour;
		if (polygon.getVertices().size() != points.size())
			throw new IllegalArgumentException("Ruled contour loses paired vertices at model resolution");
		return polygon;
	}

	static final class Mapping {
		final List<Vector3d> a = new ArrayList<>(), b = new ArrayList<>();
		final List<Double> parameters = new ArrayList<>();
		final double score;
		final double normalVariation;


		private Mapping(double score, double normalVariation) {
			this.score = score;
			this.normalVariation = normalVariation;
		}

		/** Refines only the ranked correspondence; near-original samples are skipped on either profile. */
		Mapping refine(int segments) {
			if (segments < 1)
				throw new IllegalArgumentException("Contour segments must be positive");
			if (segments == 1)
				return this;
			Mapping result = new Mapping(score, normalVariation);
			int sample = 0;
			for (int i = 0; i < a.size(); i++) {
				int j = (i + 1) % a.size();
				double lo = parameters.get(i), hi = j == 0 ? 1 : parameters.get(j);
				result.a.add(a.get(i));
				result.b.add(b.get(i));
				result.parameters.add(lo);
				while (sample < segments && (double) sample / segments <= lo)
					sample++;
				while (sample < segments && (double) sample / segments < hi) {
					double u = (double) sample++ / segments;
					double t = (u - lo) / (hi - lo);
					Vector3d ap = a.get(i).plus(a.get(j).minus(a.get(i)).times(t));
					Vector3d bp = b.get(i).plus(b.get(j).minus(b.get(i)).times(t));
					int previous = result.a.size() - 1;
					if (tooClose(ap, result.a.get(previous)) || tooClose(bp, result.b.get(previous))
							|| tooClose(ap, a.get(j)) || tooClose(bp, b.get(j)))
						continue;
					result.a.add(ap);
					result.b.add(bp);
					result.parameters.add(u);
				}
			}
			return result;
		}

		private static boolean tooClose(Vector3d a, Vector3d b) {
			return a.minus(b).magnitude() <= Plane.getEPSILON();
		}

		Mapping(Boundary first, Boundary second, double phase) {
			// Coalesce only opposing knots within model resolution; retain both original corners;
			double tolerance = Plane.getEPSILON() / Math.max(first.length, second.length);
			List<Knot> knots = new ArrayList<>();
			for (int i = 0; i < first.points.size(); i++)
				knots.add(new Knot(first.knots[i], first.points.get(i), true));
			for (int i = 0; i < second.points.size(); i++) {
				double s = wrap(second.knots[i] - phase);
				if (1 - s <= tolerance)
					s = 0;
				knots.add(new Knot(s, second.points.get(i), false));
			}
			Collections.sort(knots, Comparator.comparingDouble(knot -> knot.s));
			for (int i = 0; i < knots.size(); i++) {
				Knot knot = knots.get(i);
				Vector3d ap = knot.first ? knot.point : first.at(knot.s);
				Vector3d bp = knot.first ? second.at(wrap(knot.s + phase)) : knot.point;
				if (i + 1 < knots.size() && knots.get(i + 1).s - knot.s <= tolerance) {
					Knot other = knots.get(++i);
					if (knot.first == other.first)
						throw new IllegalArgumentException("Original boundary knots are too close");
					if (other.first)
						ap = other.point;
					else
						bp = other.point;
				}
				a.add(ap);
				b.add(bp);
				parameters.add(knot.s);
			}
			double integral = 0, variation = 0;
			for (int i = 0; i < a.size(); i++) {
				int j = (i + 1) % a.size();
				if (a.get(i).minus(a.get(j)).magnitude() <= Plane.getEPSILON()
						|| b.get(i).minus(b.get(j)).magnitude() <= Plane.getEPSILON())
					throw new IllegalArgumentException("Ruled mapping has an unrepresentable boundary interval");
				Vector3d d0 = a.get(i).minus(b.get(i)), d1 = a.get(j).minus(b.get(j));
				double interval = (j == 0 ? 1 : parameters.get(j)) - parameters.get(i);
				integral += interval * (d0.dot(d0) + d0.dot(d1) + d1.dot(d1)) / 3;
				Vector3d edgeA = a.get(j).minus(a.get(i)), edgeB = b.get(j).minus(b.get(i));
				Vector3d[] normals = {edgeA.cross(d0), edgeA.cross(d1), edgeB.cross(d0), edgeB.cross(d1)};
				// Bilinear patch normals are affine in the two surface parameters;
				for (int k = 0; k < normals.length; k++) {
					double length = normals[k].magnitude();
					if (!Double.isFinite(length) || length == 0)
						throw new IllegalArgumentException("Degenerate ruled patch tangent");
					normals[k] = normals[k].dividedBy(length);
				}
				for (int p = 0; p < normals.length; p++)
					for (int q = p + 1; q < normals.length; q++)
						variation = Math.max(variation, 1 - Math.max(-1, Math.min(1, normals[p].dot(normals[q]))));
			}
			score = integral;
			normalVariation = variation;
		}
	}

	private static final class Knot {
		final double s;
		final Vector3d point;
		final boolean first;
		Knot(double s, Vector3d point, boolean first) {
			this.s = s;
			this.point = point;
			this.first = first;
		}
	}

	static final class Boundary {
		final List<Vector3d> points;
		final double[] knots;
		final double length;
		Boundary(List<Vector3d> source) {
			points = new ArrayList<>(source);
			int start = 0;
			for (int i = 1; i < points.size(); i++) {
				Vector3d p = points.get(i), q = points.get(start);
				int comparison = Double.compare(p.x, q.x);
				if (comparison == 0)
					comparison = Double.compare(p.y, q.y);
				if (comparison == 0)
					comparison = Double.compare(p.z, q.z);
				if (comparison < 0)
					start = i;
			}
			Collections.rotate(points, -start);
			knots = new double[points.size() + 1];
			for (int i = 0; i < points.size(); i++)
				knots[i + 1] = knots[i] + points.get(i).minus(points.get((i + 1) % points.size())).magnitude();
			length = knots[points.size()];
			for (int i = 0; i < knots.length; i++)
				knots[i] /= length;
		}

		Vector3d at(double s) {
			int index = java.util.Arrays.binarySearch(knots, s);
			if (index >= 0)
				return points.get(index % points.size());
			index = -index - 2;
			Vector3d p = points.get(index), q = points.get((index + 1) % points.size());
			return p.plus(q.minus(p).times((s - knots[index]) / (knots[index + 1] - knots[index])));
		}
	}

	private static double wrap(double value) {
		return value - Math.floor(value);
	}
}
