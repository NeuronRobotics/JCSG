package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class LoftTest {

	private static Polygon square(double z) throws ColinearPointsException {
		return profile("square4", z);
	}

	private static Polygon profile(String name, double z) throws ColinearPointsException {
		return LoftTestArtifacts.profile(name).transformed(new Transform().translateZ(z));
	}

	@Test
	public void equalCountPrismHasAnalyticMeasurements() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/equalCountPrismHasAnalyticMeasurements");
		CSG solid = LoftTestArtifacts.loft("LoftTest/equalCountPrismHasAnalyticMeasurements/1", square(0), square(3));
		assertEquals(48, solid.getVolume(), 1e-6);
		assertEquals(80, solid.getSurfaceArea(), 1e-6);
		assertWatertight(solid);
	}

	@Test
	public void unequalSubdividedContourRetainsPrism() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/unequalSubdividedContourRetainsPrism");
		Polygon top = profile("square-subdivided8", 3);
		CSG solid = LoftTestArtifacts.loft("LoftTest/unequalSubdividedContourRetainsPrism/1", square(0), top);
		assertEquals(48, solid.getVolume(), 1e-6);
		assertEquals(80, solid.getSurfaceArea(), 1e-6);
		assertWatertight(solid);
	}

	@Test
	public void unequalWindingAndCyclicStarts() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/unequalWindingAndCyclicStarts");
		Polygon top = profile("unequal5", 3);
		for (int shift = 0; shift < 5; shift++) {
			List<Vector3d> points = new ArrayList<>(top.getPoints());
			Collections.rotate(points, shift);
			for (int reverse = 0; reverse < 2; reverse++) {
				assertEquals(48,
						LoftTestArtifacts.loft(
								"LoftTest/unequalWindingAndCyclicStarts/1" + "-shift=" + shift + "-reverse=" + reverse,
								square(0), Polygon.fromPoints(points)).getVolume(),
						1e-6);
				Collections.reverse(points);
			}
		}
	}

	@Test
	public void lShapeToOvalPositionsAndOrientations() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/lShapeToOvalPositionsAndOrientations");
		Polygon bottom = profile("l6", 0);
		for (double dx : new double[]{-1, 0, 1}) {
			for (double tilt : new double[]{-0.2, 0, 0.2}) {
				for (double rotation : new double[]{0, 0.5, 1}) {
					List<Vector3d> points = new ArrayList<>();
					for (Vector3d source : LoftTestArtifacts.profile("oval20").getPoints()) {
						double rx = source.x * Math.cos(rotation) - source.y * Math.sin(rotation);
						double ry = source.x * Math.sin(rotation) + source.y * Math.cos(rotation);
						points.add(new Vector3d(2 + dx + rx, 2 + ry, 6 + tilt * rx));
					}
					CSG solid;
					try {
						solid = LoftTestArtifacts.loft("LoftTest/lShapeToOvalPositionsAndOrientations/1" + "-dx=" + dx
								+ "-tilt=" + tilt + "-rotation=" + rotation, bottom, Polygon.fromPoints(points));
					} catch (IllegalArgumentException e) {
						throw new AssertionError("dx=" + dx + " tilt=" + tilt + " rotation=" + rotation, e);
					}
					assertTrue(solid.getVolume() > 0);
					assertTrue(solid.getSurfaceArea() > 0);
				}
			}
		}
	}

	@Test
	public void dissimilarUShapesWithUnequalVertexCountsFormWatertightLoft() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/dissimilarUShapesWithUnequalVertexCountsFormWatertightLoft");
		Polygon bottom = profile("u-bottom", 0);
		Polygon top = profile("u-top", 6);
		CSG solid = LoftTestArtifacts.loft("LoftTest/dissimilarUShapesWithUnequalVertexCountsFormWatertightLoft/1",
				bottom, top);
		assertTrue(Double.isFinite(solid.getVolume()) && solid.getVolume() > 0);
		assertTrue(Double.isFinite(solid.getSurfaceArea()) && solid.getSurfaceArea() > 0);
		assertWatertight(solid);
		LoftGeometry.validateMesh(solid.getPolygons());
	}

	@Test
	public void rejectsContactAndIntersectingPlaneLines() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/rejectsContactAndIntersectingPlaneLines");
		reject("LoftTest/rejectsContactAndIntersectingPlaneLines/1", square(0), square(0));
		reject("LoftTest/rejectsContactAndIntersectingPlaneLines/2", square(0),
				square(0).transformed(new Transform().translateX(4)));
		reject("LoftTest/rejectsContactAndIntersectingPlaneLines/3", square(0),
				square(0).transformed(new Transform().scale(0.25).translate(1, 1, 0)));
		List<Vector3d> tiltedPoints = new ArrayList<>();
		for (Vector3d v : square(0).getPoints())
			tiltedPoints.add(new Vector3d(8 + v.x / 4, v.y / 2, -1 + v.x / 2));
		Polygon tilted = Polygon.fromPoints(tiltedPoints);
		reject("LoftTest/rejectsContactAndIntersectingPlaneLines/4", square(0), tilted);
		reject("LoftTest/rejectsContactAndIntersectingPlaneLines/5", tilted, square(0));
	}

	@Test
	public void rejectsTwistedEqualCountSidesBeforeNativeRepair() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/rejectsTwistedEqualCountSidesBeforeNativeRepair");
		List<Vector3d> points = new ArrayList<>(square(3).getPoints());
		Collections.rotate(points, 2);
		rejectFast("LoftTest/rejectsTwistedEqualCountSidesBeforeNativeRepair/1", square(0), Polygon.fromPoints(points));
	}

	@Test
	public void meshIntersectionValidationIncludesAdjacentCoplanarOverlap() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/meshIntersectionValidationIncludesAdjacentCoplanarOverlap");
		Polygon a = Polygon.fromPoints(new Vector3d(0, 0, 0), new Vector3d(4, 0, 0), new Vector3d(0, 4, 0));
		Polygon b = Polygon.fromPoints(new Vector3d(0, 0, 0), new Vector3d(4, 0, 0), new Vector3d(1, 1, 0));
		try {
			LoftGeometry.validateMesh(Arrays.asList(a, b));
			fail("Overlapping adjacent triangles must be rejected");
		} catch (IllegalArgumentException expected) {
		}
	}

	@Test
	public void negativeDirectionAndOppositeWindingPreserveAnchors() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/negativeDirectionAndOppositeWindingPreserveAnchors");
		List<Vector3d> points = new ArrayList<>(square(-3).getPoints());
		Collections.reverse(points.subList(1, points.size()));
		assertEquals(48, LoftTestArtifacts.loft("LoftTest/negativeDirectionAndOppositeWindingPreserveAnchors/1",
				square(0), Polygon.fromPoints(points)).getVolume(), 1e-6);
		assertEquals(48,
				LoftTestArtifacts
						.loft("LoftTest/negativeDirectionAndOppositeWindingPreserveAnchors/2", square(0), square(-3))
						.getVolume(),
				1e-6);
	}

	@Test
	public void rejectsInvalidContoursAndCoplanarDisjointPair() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/rejectsInvalidContoursAndCoplanarDisjointPair");
		reject("LoftTest/rejectsInvalidContoursAndCoplanarDisjointPair/1", square(0),
				square(0).transformed(new Transform().translateX(10)));
		Polygon nonplanar = square(3);
		nonplanar.getVertices().get(2).pos.z += 1;
		reject("LoftTest/rejectsInvalidContoursAndCoplanarDisjointPair/2", square(0), nonplanar);
		Polygon nonfinite = square(3);
		nonfinite.getVertices().get(2).pos.x = Double.NaN;
		reject("LoftTest/rejectsInvalidContoursAndCoplanarDisjointPair/3", square(0), nonfinite);
		reject("LoftTest/rejectsInvalidContoursAndCoplanarDisjointPair/4", square(0), profile("self-crossing", 3));
	}

	@Test
	public void concaveAnchorRejectedByFastModeSucceedsWithOptimizedSearch() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/concaveAnchorRejectedByFastModeSucceedsWithOptimizedSearch");
		List<Vector3d> anchors = new ArrayList<>(profile("l6", 0).getPoints());
		Collections.rotate(anchors, -3);
		Polygon bottom = Polygon.fromPoints(anchors);
		rejectFast("LoftTest/concaveAnchorRejectedByFastModeSucceedsWithOptimizedSearch/fast", bottom, oval(20));
		assertTrue(
				LoftTestArtifacts.loft("LoftTest/concaveAnchorRejectedByFastModeSucceedsWithOptimizedSearch/optimized",
						bottom, oval(20), Loft.Mode.OPTIMIZED).getVolume() > 0);
	}

	@Test
	public void largeUnequalContoursInHorizontalAndVerticalPlanes() throws Throwable {
		LoftTestArtifacts.beginCase("LoftTest/largeUnequalContoursInHorizontalAndVerticalPlanes");
		Polygon bottom = profile("l6", 0);
		for (int count : new int[]{256, 1024}) {
			Polygon top = oval(count);
			for (int orientation = 0; orientation < 2; orientation++) {
				long start = System.nanoTime();
				CSG solid = LoftTestArtifacts.loft("LoftTest/largeUnequalContoursInHorizontalAndVerticalPlanes/1"
						+ "-count=" + count + "-orientation=" + orientation, bottom, top);
				assertTrue(solid.getVolume() > 0);
				assertWatertight(solid);
				System.out.println("Loft L/oval " + count + " orientation " + orientation + ": "
						+ (System.nanoTime() - start) / 1000000 + " ms");
				bottom = permute(bottom);
				top = permute(top);
			}
			bottom = profile("l6", 0);
		}
	}

	private static Polygon oval(int count) throws ColinearPointsException {
		return profile("oval" + count, 6).transformed(new Transform().translate(1, 2, 0));
	}

	private static Polygon permute(Polygon polygon) throws ColinearPointsException {
		List<Vector3d> points = new ArrayList<>();
		for (Vector3d p : polygon.getPoints())
			points.add(new Vector3d(p.z, p.x, p.y));
		return Polygon.fromPoints(points);
	}

	private static void assertWatertight(CSG solid) {
		long[] triangles = solid.getTriangles();
		assertNotNull(triangles);
		Map<String, Integer> uses = new HashMap<>();
		Map<String, Integer> directions = new HashMap<>();
		for (int i = 0; i < triangles.length; i += 3) {
			for (int j = 0; j < 3; j++) {
				long a = triangles[i + j], b = triangles[i + (j + 1) % 3];
				String edge = Math.min(a, b) + ":" + Math.max(a, b);
				uses.put(edge, uses.containsKey(edge) ? uses.get(edge) + 1 : 1);
				int sign = a < b ? 1 : -1;
				directions.put(edge, directions.containsKey(edge) ? directions.get(edge) + sign : sign);
			}
		}
		for (String edge : uses.keySet()) {
			assertEquals(2, uses.get(edge).intValue());
			assertEquals(0, directions.get(edge).intValue());
		}
	}

	private static void rejectFast(String label, Polygon first, Polygon second) throws Throwable {
		try {
			LoftTestArtifacts.loft(label, first, second, Loft.Mode.FAST);
			fail("Invalid fast correspondence must be rejected");
		} catch (IllegalArgumentException expected) {
		}
	}

	private static void reject(String label, Polygon first, Polygon second) throws Throwable {
		try {
			LoftTestArtifacts.loft(label, first, second);
			fail("Invalid loft must be rejected");
		} catch (IllegalArgumentException expected) {
		}
	}
}
