package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LoftSmoothRuledTest {
	@Test
	public void phaseSelectionAvoidsTwistInsteadOfOnlyShorteningConnections() throws Throwable {
		Polygon a = LoftTestArtifacts.profile("l6");
		Polygon b = LoftTestArtifacts.profile("oval20").transformed(new Transform().translate(1, 2, 6));
		Loft.SearchOptions options = new Loft.SearchOptions(16, 65536, 32, 8);
		LoftSmoothRuled.Boundary first = new LoftSmoothRuled.Boundary(a.getPoints());
		LoftSmoothRuled.Boundary second = new LoftSmoothRuled.Boundary(b.getPoints());
		List<LoftSmoothRuled.Mapping> candidates = new ArrayList<>();
		for (int i = 0; i < options.maxSeams; i++)
			candidates.add(new LoftSmoothRuled.Mapping(first, second, (double) i / options.maxSeams));
		Collections.sort(candidates, java.util.Comparator.comparingDouble(candidate -> candidate.score));
		LoftSmoothRuled.Mapping shortest = candidates.get(0).refine(options.contourSegments);
		List<Polygon> shortestSides = LoftSmoothRuled.bands(Polygon.fromPoints(shortest.a),
				Polygon.fromPoints(shortest.b), options.surfaceSegments);
		LoftGeometry.validateMesh(shortestSides);
		LoftSmoothRuled smooth = new LoftSmoothRuled(a, b, options);
		assertTrue("Correspondence must reduce artificial diagonal creases, not only connector distance",
				maxDiagonalAngle(smooth.sides) < 0.8 * maxDiagonalAngle(shortestSides));
		assertTrue("Avoid excessive extra connector length for the L/oval fixture",
				integratedDistance(smooth.first, smooth.second) < 1.05 * shortest.score);
	}

	@Test
	public void concaveComparisonsPreserveBoundariesWithoutCollapsedArcs() throws Throwable {
		String label = "LoftSmoothRuledTest/concaveComparisons";
		LoftTestArtifacts.beginCase(label);
		for (String profile : new String[]{"oval20", "oval1024", "u-top"}) {
			Polygon a = LoftTestArtifacts.profile(profile.equals("u-top") ? "u-bottom" : "l6");
			Polygon b = LoftTestArtifacts.profile(profile).transformed(new Transform().translate(1, 2, 6));
			LoftSmoothRuled ruled = new LoftSmoothRuled(a, b, Loft.SearchOptions.DEFAULT);
			assertBoundary(a, ruled.first);
			assertBoundary(b, ruled.second);
			List<Vector3d> aa = ruled.first.getPoints(), bb = ruled.second.getPoints();
			double maxTwist = 0;
			for (int i = 0; i < aa.size(); i++) {
				int j = (i + 1) % aa.size();
				Vector3d da = aa.get(j).minus(aa.get(i));
				Vector3d db = bb.get(j).minus(bb.get(i));
				assertTrue("No source arc collapses to a corner", da.magnitude() > Plane.getEPSILON());
				assertTrue("No target arc collapses to a corner", db.magnitude() > Plane.getEPSILON());
				maxTwist = Math.max(maxTwist, da.minus(db).magnitude());
			}
			double diagonalBefore = maxDiagonalAngle(LoftSmoothRuled.bands(ruled.first, ruled.second, 1));
			double diagonalAfter = maxDiagonalAngle(ruled.sides);
			assertTrue("Height subdivision must reduce the artificial diagonal crease",
					diagonalAfter < diagonalBefore / 2);
			long started = System.nanoTime();
			CSG mesh = LoftTestArtifacts.loft(label + "/" + profile + "-smooth-ruled", a, b, Loft.Mode.SMOOTH_RULED);
			LoftTopology.validateClosedEdges(mesh);
			assertTrue(mesh.getVolume() > 0);
			assertTrue(mesh.getSurfaceArea() > 0);
			System.out.println("SMOOTH_RULED " + profile + " knots=" + ruled.first.getPoints().size()
					+ " collapsedArc=0 maxBilinearError=" + maxTwist / (4 * Loft.SearchOptions.DEFAULT.surfaceSegments)
					+ " oneStripError=" + maxTwist / 4 + " diagonalAngle1="
					+ maxDiagonalAngle(LoftSmoothRuled.bands(ruled.first, ruled.second, 1)) + " diagonalAngleRefined="
					+ maxDiagonalAngle(ruled.sides) + " volume=" + mesh.getVolume() + " area=" + mesh.getSurfaceArea()
					+ " millis=" + (System.nanoTime() - started) / 1000000);
			LoftTestArtifacts.loft(label + "/" + profile + "-previous-nearest-boundary", a, b,
					Loft.Mode.NEAREST_BOUNDARY);
		}
	}

	@Test
	public void straightGeneratorsAndBilinearErrorConverge() throws Throwable {
		Polygon a = LoftTestArtifacts.profile("l6");
		Polygon b = LoftTestArtifacts.profile("oval20").transformed(new Transform().translate(1, 2, 6));
		LoftSmoothRuled ruled = new LoftSmoothRuled(a, b, Loft.SearchOptions.DEFAULT);
		double previousAngle = Double.POSITIVE_INFINITY;
		for (int segments : new int[]{1, 2, 8, 16}) {
			List<Polygon> sides = LoftSmoothRuled.bands(ruled.first, ruled.second, segments);
			assertEquals(2 * segments * ruled.first.getPoints().size(), sides.size());
			double angle = maxDiagonalAngle(sides);
			assertTrue("Diagonal crease converges with height resolution", angle < previousAngle);
			previousAngle = angle;
			for (Polygon triangle : sides)
				for (Vector3d p : triangle.getPoints()) {
					double t = p.z / 6;
					boolean onGenerator = false;
					for (int i = 0; i < ruled.first.getPoints().size(); i++) {
						Vector3d start = ruled.first.getPoints().get(i), end = ruled.second.getPoints().get(i);
						if (p.minus(start.plus(end.minus(start).times(t))).magnitude() < 1e-10)
							onGenerator = true;
					}
					assertTrue(onGenerator);
				}
			// At a strip diagonal midpoint, bilinear interpolation differs by exactly twist/(4*segments);
			for (int i = 0; i < ruled.first.getPoints().size(); i++) {
				int j = (i + 1) % ruled.first.getPoints().size();
				Vector3d a0 = ruled.first.getPoints().get(i), a1 = ruled.first.getPoints().get(j);
				Vector3d b0 = ruled.second.getPoints().get(i), b1 = ruled.second.getPoints().get(j);
				Vector3d diagonal = a1.plus(a0.plus(b0.minus(a0).times(1.0 / segments))).times(.5);
				Vector3d exact = a0.plus(a1).times(.5).times(1 - .5 / segments)
						.plus(b0.plus(b1).times(.5).times(.5 / segments));
				double expected = a0.minus(a1).minus(b0).plus(b1).magnitude() / (4 * segments);
				assertEquals(expected, diagonal.minus(exact).magnitude(), 1e-12);
			}
		}
	}

	@Test
	public void windingRelabellingTiltAndNearCoincidentKnots() throws Throwable {
		String label = "LoftSmoothRuledTest/placements";
		LoftTestArtifacts.beginCase(label);
		for (int placement = 0; placement < 4; placement++) {
			Polygon a = LoftTestArtifacts.profile("square4");
			Polygon b = LoftTestArtifacts.profile("square-subdivided8").transformed(
					new Transform().scale(1 + Plane.getEPSILON() / 100).translateZ(placement == 0 ? -3 : 3));
			List<Vector3d> points = new ArrayList<>(b.getPoints());
			Collections.rotate(points, placement);
			if (placement % 2 == 1)
				Collections.reverse(points);
			b = Polygon.fromPoints(points);
			if (placement == 2)
				b = b.transformed(new Transform().rotX(15));
			Transform rigid = new Transform().rotX(placement * 13).rotY(placement * 7);
			CSG mesh = LoftTestArtifacts.loft(label + "/" + placement, a.transformed(rigid), b.transformed(rigid),
					Loft.Mode.SMOOTH_RULED);
			LoftTopology.validateClosedEdges(mesh);
			assertTrue(mesh.getVolume() > 0);
		}
	}

	@Test
	public void concaveMappingIsIndependentOfCyclicLabelsAndWinding() throws Throwable {
		String label = "LoftSmoothRuledTest/concaveRelabelling";
		LoftTestArtifacts.beginCase(label);
		Polygon first = LoftTestArtifacts.profile("l6");
		Polygon second = LoftTestArtifacts.profile("oval20").transformed(new Transform().translate(1, 2, 6));
		CSG baseline = Loft.polygons(first, second);
		for (int shift = 0; shift < first.getPoints().size(); shift++) {
			List<Vector3d> a = new ArrayList<>(first.getPoints()), b = new ArrayList<>(second.getPoints());
			Collections.rotate(a, shift);
			Collections.rotate(b, 3 * shift);
			if (shift % 2 == 1)
				Collections.reverse(a);
			if (shift % 3 == 1)
				Collections.reverse(b);
			CSG mesh = LoftTestArtifacts.loft(label + "/" + shift, Polygon.fromPoints(a), Polygon.fromPoints(b),
					Loft.Mode.SMOOTH_RULED);
			assertEquals(baseline.getVolume(), mesh.getVolume(), 1e-10);
			assertEquals(baseline.getSurfaceArea(), mesh.getSurfaceArea(), 1e-10);
			LoftTopology.validateClosedEdges(mesh);
		}
	}

	@Test
	public void defaultUsesRuledSurfaceAndOptionsRemainExplicit() throws Throwable {
		Polygon a = LoftTestArtifacts.profile("l6");
		Polygon b = LoftTestArtifacts.profile("oval20").transformed(new Transform().translate(1, 2, 6));
		CSG implicit = Loft.polygons(a, b);
		CSG explicit = Loft.polygons(a, b, Loft.Mode.SMOOTH_RULED);
		assertTrue(java.util.Arrays.equals(explicit.getVertices(), implicit.getVertices()));
		assertTrue(java.util.Arrays.equals(explicit.getTriangles(), implicit.getTriangles()));
		assertEquals(32L, (long) new Loft.SearchOptions(4, 1, 2).surfaceSegments);
		try {
			new Loft.SearchOptions(4, 1, 2, 0);
			fail("Zero height segments must be rejected");
		} catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("segments"));
		}
		Polygon square = LoftTestArtifacts.profile("square4");
		LoftSmoothRuled.Mapping mapping = new LoftSmoothRuled.Mapping(new LoftSmoothRuled.Boundary(square.getPoints()),
				new LoftSmoothRuled.Boundary(square.transformed(new Transform().translateZ(3)).getPoints()), 0);
		assertEquals("Exact integrated squared distance for a prism", 9, mapping.score, 1e-12);
	}

	static double maxDiagonalAngle(List<Polygon> triangles) {
		double maximum = 0;
		for (int i = 0; i < triangles.size(); i += 2) {
			Vector3d a = triangles.get(i).getPlane().getNormal();
			Vector3d b = triangles.get(i + 1).getPlane().getNormal();
			maximum = Math.max(maximum, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a.dot(b))))));
		}
		return maximum;
	}

	private static double integratedDistance(Polygon first, Polygon second) {
		List<Vector3d> a = first.getPoints(), b = second.getPoints();
		double perimeter = 0, integral = 0;
		for (int i = 0; i < a.size(); i++) {
			int j = (i + 1) % a.size();
			double length = a.get(i).minus(a.get(j)).magnitude();
			Vector3d d0 = a.get(i).minus(b.get(i)), d1 = a.get(j).minus(b.get(j));
			perimeter += length;
			integral += length * (d0.dot(d0) + d0.dot(d1) + d1.dot(d1)) / 3;
		}
		return integral / perimeter;
	}

	static void assertBoundary(Polygon original, Polygon refined) {
		List<Vector3d> originalPoints = original.getPoints(), refinedPoints = refined.getPoints();
		for (Vector3d point : originalPoints)
			assertTrue("Every original corner is retained exactly",
					refinedPoints.stream().anyMatch(p -> p.minus(point).magnitude() == 0));
		for (Vector3d point : refinedPoints) {
			double distance = Double.POSITIVE_INFINITY;
			for (int i = 0; i < originalPoints.size(); i++) {
				Vector3d p = originalPoints.get(i), q = originalPoints.get((i + 1) % originalPoints.size());
				Vector3d edge = q.minus(p);
				double t = Math.max(0, Math.min(1, point.minus(p).dot(edge) / edge.dot(edge)));
				distance = Math.min(distance, point.minus(p.plus(edge.times(t))).magnitude());
			}
			assertTrue(distance < 1e-10);
		}
	}
}
