package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Extrude;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.Optional;
import java.util.function.ToIntBiFunction;

/** Bounded candidate search; path costs do not encode history-dependent collisions. */
final class LoftOptimized {
	private LoftOptimized() {
	}

	enum ClosingPolicy {
		UNRESTRICTED, DEFERRED
	}

	static List<Polygon> sides(Polygon first, Polygon second, Loft.SearchOptions options)
			throws ColinearPointsException {
		return sides(first, second, options, (a, b) -> 0);
	}

	static List<Polygon> sides(Polygon first, Polygon second, Loft.SearchOptions options,
			ToIntBiFunction<Vector3d, Vector3d> preference) throws ColinearPointsException {
		List<Vector3d> a = canonical(first.getPoints()), b = canonical(second.getPoints());
		if (a.size() == b.size())
			return equalCount(a, b, options, preference);
		boolean swapped = a.size() < b.size();
		if (swapped) {
			List<Vector3d> t = a;
			a = b;
			b = t;
		}
		List<int[]> seams = seams(a, b, options.maxSeams);
		Optional<List<Polygon>> best = Optional.empty();
		double bestCost = Double.POSITIVE_INFINITY;
		int bestPreference = -1;
		for (int[] seam : seams) {
			boolean full = ((long) a.size() + 1) * ((long) b.size() + 1) <= options.fullGridCells;
			int[] widths = full
					? new int[]{b.size(), options.bandWidth}
					: new int[]{options.bandWidth, options.bandWidth * 2};
			for (int attempt = 0; attempt < widths.length; attempt++) {
				if (attempt > 0 && Math.min(widths[0], b.size()) == Math.min(widths[1], b.size()))
					continue;
				for (ClosingPolicy policy : ClosingPolicy.values()) {
					Optional<List<Polygon>> path = path(a, b, seam[0], seam[1], widths[attempt], policy, preference);
					if (!path.isPresent())
						continue;
					List<Polygon> candidate = path.get();
					double cost = cost(candidate);
					int preferred = preference(candidate, preference);
					// Restricting the same grid cannot improve its minimum additive cost;
					if (preferred < bestPreference || (preferred == bestPreference && cost >= bestCost))
						continue;
					try {
						LoftGeometry.validateMesh(candidate);
					} catch (IllegalArgumentException rejected) {
						continue;
					}
					best = Optional.of(candidate);
					bestCost = cost;
					bestPreference = preferred;
					break;
				}
			}
		}
		// If every DP candidate folds, accept the first valid collision-aware walk;
		if (!best.isPresent()) {
			fallback : for (int[] seam : seams) {
				List<Vector3d> aa = rotate(a, seam[0]), bb = rotate(b, seam[1]);
				for (int direction = 0; direction < 2; direction++) {
					List<Polygon> candidate = new ArrayList<>();
					try {
						LoftGreedy.stitch(bb, aa, candidate, 0, direction == 0);
						LoftGeometry.validateMesh(candidate);
						best = Optional.of(candidate);
						break fallback;
					} catch (IllegalArgumentException rejected) {
						// This candidate cannot close; other seams remain independent;
					}
					Collections.reverse(aa.subList(1, aa.size()));
					Collections.reverse(bb.subList(1, bb.size()));
				}
			}
		}
		if (!best.isPresent())
			throw new IllegalArgumentException(
					"No nonintersecting loft candidate within search budgets (seams=" + options.maxSeams
							+ ", fullGridCells=" + options.fullGridCells + ", bandWidth=" + options.bandWidth + ")");
		if (swapped) {
			List<Polygon> oriented = new ArrayList<>();
			for (Polygon triangle : best.get())
				oriented.add(triangle.flipped());
			return oriented;
		}
		return best.get();
	}

	private static List<Polygon> equalCount(List<Vector3d> a, List<Vector3d> b, Loft.SearchOptions options,
			ToIntBiFunction<Vector3d, Vector3d> preference) throws ColinearPointsException {
		Optional<List<Polygon>> best = Optional.empty();
		double bestCost = Double.POSITIVE_INFINITY;
		int bestPreference = -1;
		for (int[] seam : seams(a, b, options.maxSeams)) {
			List<Polygon> candidate = Extrude.monotoneExtrude(Polygon.fromPoints(rotate(b, seam[1])),
					Polygon.fromPoints(rotate(a, seam[0])));
			if (candidate.size() != 2 * a.size())
				continue;
			double cost = cost(candidate);
			int preferred = preference(candidate, preference);
			if (preferred < bestPreference || (preferred == bestPreference && cost >= bestCost))
				continue;
			try {
				LoftGeometry.validateMesh(candidate);
			} catch (IllegalArgumentException rejected) {
				continue;
			}
			best = Optional.of(candidate);
			bestCost = cost;
			bestPreference = preferred;
		}
		if (!best.isPresent())
			throw new IllegalArgumentException(
					"No nonintersecting equal-count loft correspondence within seam budget " + options.maxSeams);
		return best.get();
	}

	private static List<Vector3d> canonical(List<Vector3d> points) {
		int start = 0;
		for (int i = 1; i < points.size(); i++) {
			Vector3d p = points.get(i), q = points.get(start);
			int cmp = Double.compare(p.x, q.x);
			if (cmp == 0)
				cmp = Double.compare(p.y, q.y);
			if (cmp == 0)
				cmp = Double.compare(p.z, q.z);
			if (cmp < 0)
				start = i;
		}
		return rotate(points, start);
	}

	private static List<Vector3d> rotate(List<Vector3d> points, int start) {
		List<Vector3d> result = new ArrayList<>(points);
		Collections.rotate(result, -start);
		return result;
	}

	private static List<int[]> seams(List<Vector3d> a, List<Vector3d> b, int budget) {
		List<int[]> result = new ArrayList<>();
		// Split the budget between both contours; short contours contribute every anchor;
		int fromA = Math.min(a.size(), budget / 2 + budget % 2);
		int fromB = Math.min(b.size(), budget - fromA);
		for (int k = 0; k < fromA; k++) {
			int i = (int) ((long) k * a.size() / fromA);
			result.add(new int[]{i, nearest(a.get(i), b)});
		}
		for (int k = 0; k < fromB; k++) {
			int j = (int) ((long) k * b.size() / fromB), i = nearest(b.get(j), a);
			boolean duplicate = false;
			for (int[] seam : result)
				if (seam[0] == i && seam[1] == j)
					duplicate = true;
			if (!duplicate)
				result.add(new int[]{i, j});
		}
		return result;
	}

	private static int nearest(Vector3d point, List<Vector3d> points) {
		int best = 0;
		double distance = Double.POSITIVE_INFINITY;
		for (int i = 0; i < points.size(); i++) {
			double d = squared(point, points.get(i));
			if (d < distance) {
				distance = d;
				best = i;
			}
		}
		return best;
	}

	private static double squared(Vector3d a, Vector3d b) {
		double x = a.x - b.x, y = a.y - b.y, z = a.z - b.z;
		return x * x + y * y + z * z;
	}

	/** Minimum additive path under the seam/band/closing policy; topology and embedding are filtered afterward. */
	static Optional<List<Polygon>> path(List<Vector3d> a, List<Vector3d> b, int sa, int sb, int width,
			ClosingPolicy closingPolicy) throws ColinearPointsException {
		return path(a, b, sa, sb, width, closingPolicy, (x, y) -> 0);
	}

	private static Optional<List<Polygon>> path(List<Vector3d> a, List<Vector3d> b, int sa, int sb, int width,
			ClosingPolicy closingPolicy, ToIntBiFunction<Vector3d, Vector3d> preference)
			throws ColinearPointsException {
		int n = a.size(), m = b.size();
		int[] low = new int[n + 1];
		byte[][] parent = new byte[n + 1][];
		double[] previous = new double[0];
		int[] previousPreference = new int[0];
		for (int i = 0; i <= n; i++) {
			int center = (int) ((long) i * m / n);
			low[i] = (int) Math.max(0L, (long) center - width);
			int high = (int) Math.min(m, (long) center + width);
			parent[i] = new byte[high - low[i] + 1];
			double[] current = new double[parent[i].length];
			int[] currentPreference = new int[parent[i].length];
			Arrays.fill(current, Double.POSITIVE_INFINITY);
			for (int j = low[i]; j <= high; j++) {
				int slot = j - low[i];
				if (i == 0 && j == 0) {
					current[slot] = 0;
					continue;
				}
				// The deferred family supplies an alternative when the unrestricted minimum folds;
				if (closingPolicy == ClosingPolicy.DEFERRED && ((i == n && j < m - 1) || (j == m && i < n - 1)))
					continue;
				double above = i > 0 && j >= low[i - 1] && j - low[i - 1] < previous.length
						? previous[j - low[i - 1]]
						: Double.POSITIVE_INFINITY;
				double left = slot > 0 ? current[slot - 1] : Double.POSITIVE_INFINITY;
				int abovePreference = Double.isFinite(above) ? previousPreference[j - low[i - 1]] : -1;
				int leftPreference = Double.isFinite(left) ? currentPreference[slot - 1] : -1;
				boolean chooseAbove = abovePreference > leftPreference
						|| (abovePreference == leftPreference && above <= left);
				double prefix = chooseAbove ? above : left;
				if (!Double.isFinite(prefix))
					continue;
				current[slot] = prefix + squared(a.get((sa + i) % n), b.get((sb + j) % m));
				currentPreference[slot] = (chooseAbove ? abovePreference : leftPreference)
						+ preference.applyAsInt(a.get((sa + i) % n), b.get((sb + j) % m));
				parent[i][slot] = (byte) (chooseAbove ? 1 : 2);
			}
			previous = current;
			previousPreference = currentPreference;
		}
		if (!Double.isFinite(previous[m - low[n]]))
			return Optional.empty();
		List<Polygon> triangles = new ArrayList<>(n + m);
		Set<Long> bridges = new HashSet<>();
		int i = n, j = m;
		while (i != 0 || j != 0) {
			boolean advanceA = parent[i][j - low[i]] == 1;
			if (advanceA)
				i--;
			else
				j--;
			// Only the final seam may repeat a cross-contour bridge;
			if (!bridges.add((long) (i % n) * m + j % m))
				return Optional.empty();
			Vector3d av = a.get((sa + i) % n), bv = b.get((sb + j) % m);
			Vector3d next = advanceA ? a.get((sa + i + 1) % n) : b.get((sb + j + 1) % m);
			triangles.add(Polygon.fromPoints(Arrays.asList(av, next, bv)));
		}
		Collections.reverse(triangles);
		return Optional.of(triangles);
	}

	private static int preference(List<Polygon> triangles, ToIntBiFunction<Vector3d, Vector3d> preference) {
		int result = 0;
		for (Polygon triangle : triangles) {
			List<Vector3d> p = triangle.getPoints();
			for (int i = 0; i < 3; i++)
				result += preference.applyAsInt(p.get(i), p.get((i + 1) % 3));
		}
		return result;
	}

	private static double cost(List<Polygon> triangles) {
		// Each cross-contour edge occurs twice; boundary-edge cost is candidate-invariant;
		double result = 0;
		for (Polygon triangle : triangles) {
			List<Vector3d> p = triangle.getPoints();
			for (int i = 0; i < 3; i++)
				result += squared(p.get(i), p.get((i + 1) % 3));
		}
		return result;
	}
}
