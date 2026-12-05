package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class LoftNearestBoundaryTest {
	@Test
	public void nearestEdgeInteriorsAreActualConnectors() throws Throwable {
		String label = "LoftNearestBoundaryTest/nearestEdgeInteriorsAreActualConnectors";
		LoftTestArtifacts.beginCase(label);
		Polygon a = LoftTestArtifacts.profile("square4");
		Polygon b = LoftTestArtifacts.profile("diamond4").transformed(new Transform().translateZ(3));
		LoftNearestBoundary refined = new LoftNearestBoundary(a, b);
		assertEquals(8, refined.first.getPoints().size());
		assertEquals(8, refined.second.getPoints().size());
		assertBoundary(a, refined.first);
		assertBoundary(b, refined.second);
		assertNearestCandidates(a, b, refined);
		List<Polygon> sides = LoftOptimized.sides(refined.first, refined.second, Loft.SearchOptions.DEFAULT,
				refined.preference);
		assertEquals(16, sides.size());
		LoftGeometry.validateMesh(sides);
		Vector3d origin = new Vector3d(0, 0, 0), projection = new Vector3d(.5, .5, 3);
		assertTrue(edge(sides, origin, projection));
		assertEquals(Math.sqrt(9.5), origin.minus(projection).magnitude(), 1e-12);
		int realized = 0;
		for (Vector3d p : a.getPoints()) {
			Vector3d q = nearest(p, b);
			assertTrue(edge(sides, p, q));
			realized++;
		}
		for (Vector3d p : b.getPoints()) {
			Vector3d q = nearest(p, a);
			assertTrue(edge(sides, p, q));
			realized++;
		}
		System.out.println("Diamond nearest original-vertex connectors: " + realized + "/8; corner length "
				+ Math.sqrt(14) + " -> " + Math.sqrt(9.5));
		for (Loft.Mode mode : new Loft.Mode[]{Loft.Mode.NEAREST_BOUNDARY, Loft.Mode.OPTIMIZED}) {
			CSG mesh = LoftTestArtifacts.loft(label + "/" + modeLabel(mode), a, b, mode);
			validate(mesh);
			if (mode == Loft.Mode.OPTIMIZED)
				assertFalse(edge(mesh.getPolygons(), origin, projection));
			else
				assertTrue(edge(mesh.getPolygons(), origin, projection));
		}
		CSG explicit = Loft.polygons(a, b, Loft.Mode.NEAREST_BOUNDARY);
		assertTrue(edge(explicit.getPolygons(), origin, projection));
	}

	@Test
	public void windingCyclicLabelsNegativeHeightAndRigidPlanes() throws Throwable {
		String label = "LoftNearestBoundaryTest/windingCyclicLabelsNegativeHeightAndRigidPlanes";
		LoftTestArtifacts.beginCase(label);
		for (int orientation = 0; orientation < 3; orientation++)
			for (int shift = 0; shift < 4; shift++) {
				Polygon a = LoftTestArtifacts.profile("square4");
				Polygon b = LoftTestArtifacts.profile("diamond4").transformed(new Transform().translateZ(-3));
				List<Vector3d> points = new ArrayList<>(b.getPoints());
				Collections.rotate(points, shift);
				if (shift % 2 == 1)
					Collections.reverse(points);
				b = Polygon.fromPoints(points);
				Transform rotation = new Transform().rotX(orientation == 1 ? 90 : orientation == 2 ? 37 : 0)
						.rotY(orientation == 2 ? 21 : 0);
				a = a.transformed(rotation);
				b = b.transformed(rotation);
				LoftNearestBoundary refined = new LoftNearestBoundary(a, b);
				assertBoundary(a, refined.first);
				assertBoundary(b, refined.second);
				assertNearestCandidates(a, b, refined);
				validate(LoftTestArtifacts.loft(label + "/orientation=" + orientation + "-shift=" + shift, a, b,
						Loft.Mode.NEAREST_BOUNDARY));
			}
	}

	@Test
	public void endpointCollinearAndSmallProfilesDoNotDensifyRecursively() throws Throwable {
		String label = "LoftNearestBoundaryTest/endpointCollinearAndSmallProfilesDoNotDensifyRecursively";
		LoftTestArtifacts.beginCase(label);
		for (double scale : new double[]{1, .001}) {
			Polygon a = LoftTestArtifacts.profile("square4").transformed(new Transform().scale(scale));
			Polygon b = LoftTestArtifacts.profile("square-subdivided8")
					.transformed(new Transform().translateZ(3 * scale).scale(scale));
			LoftNearestBoundary refined = new LoftNearestBoundary(a, b);
			assertEquals(8, refined.first.getPoints().size());
			assertEquals(8, refined.second.getPoints().size());
			assertBoundary(a, refined.first);
			assertBoundary(b, refined.second);
			assertNearestCandidates(a, b, refined);
			CSG mesh = LoftTestArtifacts.loft(label + "/scale=" + scale, a, b, Loft.Mode.NEAREST_BOUNDARY);
			validate(mesh);
			assertEquals(48 * scale * scale * scale, mesh.getVolume(), 1e-6 * scale * scale * scale);
		}
	}

	@Test
	public void nearestDistanceTiesAreStableUnderRelabellingInObliquePlanes() throws Throwable {
		String label = "LoftNearestBoundaryTest/nearestDistanceTiesAreStableUnderRelabellingInObliquePlanes";
		LoftTestArtifacts.beginCase(label);
		for (int orientation = 0; orientation < 2; orientation++) {
			Transform placement = new Transform().rotX(orientation * 37).rotY(orientation * 21);
			Polygon a = LoftTestArtifacts.profile("square4").transformed(placement);
			Polygon b = LoftTestArtifacts.profile("square4").transformed(new Transform().translate(1, 1, 3).scale(.5))
					.transformed(placement);
			LoftNearestBoundary baseline = new LoftNearestBoundary(a, b);
			for (int shift = 0; shift < 4; shift++) {
				List<Vector3d> aa = new ArrayList<>(a.getPoints()), bb = new ArrayList<>(b.getPoints());
				Collections.rotate(aa, shift);
				Collections.rotate(bb, -shift);
				if (shift % 2 == 1) {
					Collections.reverse(aa);
					Collections.reverse(bb);
				}
				LoftNearestBoundary actual = new LoftNearestBoundary(Polygon.fromPoints(aa), Polygon.fromPoints(bb));
				assertEquals(baseline.first.getPoints().size(), actual.first.getPoints().size());
				assertEquals(baseline.second.getPoints().size(), actual.second.getPoints().size());
				for (Vector3d point : baseline.first.getPoints())
					assertTrue(actual.first.getPoints().stream()
							.anyMatch(q -> point.minus(q).magnitude() <= Plane.getEPSILON()));
				for (Vector3d point : baseline.second.getPoints())
					assertTrue(actual.second.getPoints().stream()
							.anyMatch(q -> point.minus(q).magnitude() <= Plane.getEPSILON()));
				assertNearestCandidates(a, b, actual);
			}
			validate(LoftTestArtifacts.loft(label + "/orientation=" + orientation, a, b, Loft.Mode.NEAREST_BOUNDARY));
		}
	}

	@Test
	public void relativeTiltUsesThreeDimensionalClampedProjections() throws Throwable {
		String label = "LoftNearestBoundaryTest/relativeTiltUsesThreeDimensionalClampedProjections";
		LoftTestArtifacts.beginCase(label);
		for (double tilt : new double[]{-15, 15}) {
			Polygon a = LoftTestArtifacts.profile("square4");
			Polygon b = LoftTestArtifacts.profile("diamond4").transformed(new Transform().translateZ(3).rotX(tilt));
			LoftNearestBoundary refined = new LoftNearestBoundary(a, b);
			assertBoundary(a, refined.first);
			assertBoundary(b, refined.second);
			assertNearestCandidates(a, b, refined);
			validate(LoftTestArtifacts.loft(label + "/tilt=" + tilt, a, b, Loft.Mode.NEAREST_BOUNDARY));
		}
	}

	@Test
	public void projectionsWithinToleranceSnapToOriginalEndpoints() throws Throwable {
		String label = "LoftNearestBoundaryTest/projectionsWithinToleranceSnapToOriginalEndpoints";
		LoftTestArtifacts.beginCase(label);
		Polygon a = LoftTestArtifacts.profile("square4");
		Polygon b = LoftTestArtifacts.profile("square4")
				.transformed(new Transform().translate(Plane.getEPSILON() / 4, 0, 3));
		LoftNearestBoundary refined = new LoftNearestBoundary(a, b);
		assertEquals(4, refined.first.getPoints().size());
		assertEquals(4, refined.second.getPoints().size());
		assertBoundary(a, refined.first);
		assertBoundary(b, refined.second);
		assertNearestCandidates(a, b, refined);
		validate(LoftTestArtifacts.loft(label + "/nearest-boundary", a, b, Loft.Mode.NEAREST_BOUNDARY));
	}

	@Test
	public void concaveComparisonsAndLargeBoundaryQueries() throws Throwable {
		String label = "LoftNearestBoundaryTest/concaveComparisonsAndLargeBoundaryQueries";
		LoftTestArtifacts.beginCase(label);
		for (String name : new String[]{"u", "l-oval", "large"}) {
			Polygon a = LoftTestArtifacts.profile(name.equals("u") ? "u-bottom" : "l6");
			Polygon b = LoftTestArtifacts
					.profile(name.equals("u") ? "u-top" : name.equals("large") ? "oval1024" : "oval20")
					.transformed(new Transform().translate(name.equals("u") ? 0 : 1, name.equals("u") ? 0 : 2, 6));
			long start = System.nanoTime();
			LoftNearestBoundary refined = new LoftNearestBoundary(a, b);
			long refinedTime = System.nanoTime();
			assertTrue(refined.first.getPoints().size() + refined.second.getPoints().size() <= 2
					* (a.getPoints().size() + b.getPoints().size()));
			assertBoundary(a, refined.first);
			assertBoundary(b, refined.second);
			assertNearestCandidates(a, b, refined);
			List<Integer> realized = new ArrayList<>();
			for (Loft.Mode mode : new Loft.Mode[]{Loft.Mode.NEAREST_BOUNDARY, Loft.Mode.OPTIMIZED}) {
				CSG mesh = LoftTestArtifacts.loft(label + "/" + name + "-" + modeLabel(mode), a, b, mode);
				validate(mesh);
				if (!name.equals("large")) {
					int count = countNearest(mesh, a, b) + countNearest(mesh, b, a);
					realized.add(count);
					System.out.println(name + " " + mode + " realized original nearest connectors=" + count + "/"
							+ (a.getPoints().size() + b.getPoints().size()));
				}
			}
			if (!name.equals("large"))
				assertTrue("Boundary refinement must realize more exact nearest connectors",
						realized.get(0) > realized.get(1));
			System.out.println("Nearest boundary " + name + ": refinement=" + (refinedTime - start) / 1000000
					+ " ms; both meshes=" + (System.nanoTime() - start) / 1000000 + " ms");
		}
	}

	private static int countNearest(CSG mesh, Polygon source, Polygon target) {
		int result = 0;
		List<Polygon> faces = mesh.getPolygons();
		for (Vector3d p : source.getPoints())
			if (edge(faces, p, nearest(p, target)))
				result++;
		return result;
	}

	private static String modeLabel(Loft.Mode mode) {
		return mode == Loft.Mode.NEAREST_BOUNDARY ? "nearest-boundary" : "vertex-only";
	}

	private static void validate(CSG mesh) {
		assertTrue(Double.isFinite(mesh.getVolume()) && mesh.getVolume() > 0);
		assertTrue(Double.isFinite(mesh.getSurfaceArea()) && mesh.getSurfaceArea() > 0);
		LoftTopology.validateClosedEdges(mesh);
		LoftGeometry.validateMesh(mesh.getPolygons());
	}

	private static void assertBoundary(Polygon original, Polygon refined) {
		for (Vector3d p : original.getPoints())
			assertTrue(refined.getPoints().stream().anyMatch(q -> p.minus(q).magnitude() == 0));
		for (Vector3d p : refined.getPoints())
			assertTrue(p.minus(nearest(p, original)).magnitude() <= Plane.getEPSILON());
		LoftGeometry.validateContour(refined);
	}

	private static void assertNearestCandidates(Polygon a, Polygon b, LoftNearestBoundary refined) {
		assertNearestCandidates(a, b, refined.second, refined);
		assertNearestCandidates(b, a, refined.first, refined);
	}

	private static void assertNearestCandidates(Polygon source, Polygon target, Polygon refinedTarget,
			LoftNearestBoundary refined) {
		for (Vector3d point : source.getPoints()) {
			double expected = point.minus(nearest(point, target)).magnitude();
			boolean found = false;
			for (Vector3d candidate : refinedTarget.getPoints()) {
				if (refined.preference.applyAsInt(point, candidate) != 0) {
					if (Math.abs(expected - point.minus(candidate).magnitude()) <= Plane.getEPSILON())
						found = true;
				}
			}
			assertTrue("Original vertex has no nearest-boundary candidate", found);
		}
	}

	private static Vector3d nearest(Vector3d p, Polygon polygon) {
		Vector3d best = polygon.getPoints().get(0);
		double distance = Double.POSITIVE_INFINITY;
		List<Vector3d> points = polygon.getPoints();
		for (int i = 0; i < points.size(); i++) {
			Vector3d a = points.get(i), d = points.get((i + 1) % points.size()).minus(a);
			double t = Math.max(0, Math.min(1, p.minus(a).dot(d) / d.dot(d)));
			Vector3d q = a.plus(d.times(t));
			double candidate = p.minus(q).magnitude();
			if (candidate < distance) {
				best = q;
				distance = candidate;
			}
		}
		return best;
	}

	private static boolean edge(List<Polygon> faces, Vector3d a, Vector3d b) {
		for (Polygon face : faces) {
			List<Vector3d> p = face.getPoints();
			for (int i = 0; i < p.size(); i++)
				if ((p.get(i).minus(a).magnitude() < 1e-8 && p.get((i + 1) % p.size()).minus(b).magnitude() < 1e-8)
						|| (p.get(i).minus(b).magnitude() < 1e-8
								&& p.get((i + 1) % p.size()).minus(a).magnitude() < 1e-8))
					return true;
		}
		return false;
	}
}
