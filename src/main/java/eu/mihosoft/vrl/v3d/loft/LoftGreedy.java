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

/** Nearest-admissible forward/reverse correspondence; equal counts retain indices. */
final class LoftGreedy {
	private LoftGreedy() {
	}

	static List<Polygon> sides(Polygon a, Polygon b) throws ColinearPointsException {
		return sides(a, b, Loft.Validation.INTERNAL);
	}

	static List<Polygon> sides(Polygon a, Polygon b, Loft.Validation validation) throws ColinearPointsException {
		ArrayList<Polygon> faces = new ArrayList<>();
		int n = a.getVertices().size(), m = b.getVertices().size();
		if (n == m) {
			List<Polygon> sides = Extrude.monotoneExtrude(b, a);
			if (sides.size() != 2 * n)
				throw new IllegalArgumentException("Degenerate loft side");
			if (validation == Loft.Validation.INTERNAL)
				LoftGeometry.validateMesh(sides);
			faces.addAll(sides);
		} else {
			int seam = nearestIndex(a.getPoints(), b.getPoints());
			try {
				stitch(a.getPoints(), b.getPoints(), faces, seam, false);
			} catch (IllegalArgumentException forwardFailure) {
				faces.clear();
				List<Vector3d> reversedA = new ArrayList<>(a.getPoints());
				List<Vector3d> reversedB = new ArrayList<>(b.getPoints());
				Collections.reverse(reversedA.subList(1, reversedA.size()));
				Collections.reverse(reversedB.subList(1, reversedB.size()));
				try {
					stitch(reversedA, reversedB, faces, (reversedB.size() - seam) % reversedB.size(), true);
				} catch (IllegalArgumentException reverseFailure) {
					reverseFailure.addSuppressed(forwardFailure);
					throw reverseFailure;
				}
			}
		}
		return faces;
	}

	private static int nearestIndex(List<Vector3d> a, List<Vector3d> b) {
		int nearest = 0;
		double distance = Double.POSITIVE_INFINITY;
		for (int i = 0; i < b.size(); i++) {
			Vector3d delta = b.get(i).minus(a.get(0));
			double candidate = delta.dot(delta);
			if (candidate < distance) {
				distance = candidate;
				nearest = i;
			}
		}
		return nearest;
	}

	static void stitch(List<Vector3d> a, List<Vector3d> b, List<Polygon> faces, int startB, boolean reverse)
			throws ColinearPointsException {
		int startA = 0;
		// The index lives with the stitched output list and grows as triangles are appended;
		List<Polygon> seeded = new ArrayList<>(Arrays.asList(Polygon.fromPoints(a), Polygon.fromPoints(b)));
		LoftGeometry.MeshIndex index = new LoftGeometry.MeshIndex(seeded);
		int i = 0, j = 0, n = a.size(), m = b.size();
		Set<Long> bridges = new HashSet<>();
		while (i < n || j < m) {
			if (!bridges.add((long) (i % n) * m + j % m))
				throw new IllegalArgumentException("Loft correspondence repeats a cross-contour bridge");
			Vector3d av = a.get((startA + i) % n), bv = b.get((startB + j) % m);
			Vector3d an = a.get((startA + i + 1) % n), bn = b.get((startB + j + 1) % m);
			boolean canA = i < n && (i < n - 1 || j >= m - 1);
			boolean canB = j < m && (j < m - 1 || i >= n - 1);
			boolean advanceA = canA && (!canB || an.minus(bv).magnitude() <= av.minus(bn).magnitude());
			Polygon triangle = advanceA
					? Polygon.fromPoints(Arrays.asList(av, an, bv))
					: Polygon.fromPoints(Arrays.asList(av, bn, bv));
			seeded.add(triangle);
			if (!index.accepts(2)) {
				advanceA = !advanceA;
				if ((advanceA && !canA) || (!advanceA && !canB))
					throw new IllegalArgumentException("No nonintersecting contour advancement i=" + i + " j=" + j
							+ " startA=" + startA + " startB=" + startB);
				triangle = advanceA
						? Polygon.fromPoints(Arrays.asList(av, an, bv))
						: Polygon.fromPoints(Arrays.asList(av, bn, bv));
				seeded.set(2, triangle);
				if (!index.accepts(2))
					throw new IllegalArgumentException("No nonintersecting contour advancement i=" + i + " j=" + j
							+ " startA=" + startA + " startB=" + startB);
			}
			index.add(2);
			faces.add(reverse ? triangle.flipped() : triangle);
			if (advanceA)
				i++;
			else
				j++;
		}
	}

}
