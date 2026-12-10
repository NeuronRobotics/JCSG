package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BezierLoftAssemblyTest {
	private static Polygon profile(double x, double z) throws Throwable {
		return Polygon.fromPoints(Arrays.asList(new Vector3d(x - 2, -2, z), new Vector3d(x + 2, -2, z),
				new Vector3d(x + 2, 2, z), new Vector3d(x - 2, 2, z)));
	}

	private static void valid(BezierLoftAssembly.Result result, List<Polygon> profiles) {
		LoftTopology.validateClosedEdges(result.mesh);
		LoftGeometry.validateMesh(result.mesh.getPolygons());
		assertTrue(Double.isFinite(result.mesh.getVolume()) && result.mesh.getVolume() > 0);
		assertEquals(Integer.valueOf(0), result.indices.get(0));
		assertEquals(Integer.valueOf(profiles.size() - 1), result.indices.get(result.indices.size() - 1));
		for (Polygon endpoint : Arrays.asList(profiles.get(0), profiles.get(profiles.size() - 1))) {
			for (Vector3d point : endpoint.getPoints()) {
				boolean found = false;
				for (Polygon face : result.mesh.getPolygons())
					for (Vector3d vertex : face.getPoints())
						if (point.x == vertex.x && point.y == vertex.y && point.z == vertex.z)
							found = true;
				assertTrue("Original endpoint vertex must survive exactly", found);
			}
		}
	}

	@Test
	public void sidewaysAndBackwardsDeparturesUseGeometricValidation() throws Throwable {
		// Departures that do not intersect themselves must loft even across an endpoint plane.
		for (List<Polygon> profiles : Arrays.asList(Arrays.asList(profile(0, 0), profile(6, 10)),
				Arrays.asList(profile(0, 0), profile(0, -10)))) {
			BezierLoftAssembly.Result result = BezierLoftAssembly.assemble(profiles);
			assertEquals(Arrays.asList(0, 1), result.indices);
			valid(result, profiles);
		}
	}

	@Test
	public void genuinelySelfIntersectingEndpointsRequestRollback() throws Throwable {
		try {
			BezierLoftAssembly.assemble(Arrays.asList(profile(0, 0), profile(0, 10).flipped()));
			fail("A self-intersecting connection must request a control-point rollback");
		} catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("restore the previous control-point configuration"));
		}
	}

	@Test
	public void skipsInteractingMiddleProfile() throws Throwable {
		List<Polygon> profiles = Arrays.asList(profile(0, 0), profile(0, 0), profile(0, 10));
		BezierLoftAssembly.Result result = BezierLoftAssembly.assemble(profiles);
		assertEquals(Arrays.asList(0, 2), result.indices);
		valid(result, profiles);
	}

	@Test
	public void growsAlternatelyFromBothEndsWhenTheStartSideCollides() throws Throwable {
		// Sections 3..6 are accepted from the start only if the out-of-order section 4/5 are skipped;
		// the end-first alternation must still keep every non-colliding station.
		List<Polygon> profiles = Arrays.asList(profile(0, 0), profile(0, 10), profile(0, 0), profile(0, 10),
				profile(0, 0), profile(0, 10), profile(0, 20));
		BezierLoftAssembly.Result result = BezierLoftAssembly.assemble(profiles);
		valid(result, profiles);
		assertEquals(Integer.valueOf(0), result.indices.get(0));
		assertEquals(Integer.valueOf(profiles.size() - 1), result.indices.get(result.indices.size() - 1));
	}

	@Test
	public void middleSectionThatTouchesThePreviousPlaneIsSkipped() throws Throwable {
		// The coplanar middle section cannot join either neighbor; both endpoints survive.
		List<Polygon> profiles = Arrays.asList(profile(0, 0), profile(0, 10), profile(0, 10), profile(0, 20));
		BezierLoftAssembly.Result result = BezierLoftAssembly.assemble(profiles);
		valid(result, profiles);
		// Exactly one of the coplanar pair survives; both ends are always kept.
		assertEquals(3, result.indices.size());
		assertEquals(Integer.valueOf(3), result.indices.get(2));
		assertTrue(result.indices.contains(1) ^ result.indices.contains(2));
	}

	@Test
	public void endpointFailureBacktracksRatherThanReturningPrefix() throws Throwable {
		List<Polygon> profiles = Arrays.asList(profile(0, 0), profile(0, 10), profile(0, 5));
		BezierLoftAssembly.Result result = BezierLoftAssembly.assemble(profiles);
		assertEquals(Arrays.asList(0, 2), result.indices);
		valid(result, profiles);
		assertEquals(80, result.mesh.getVolume(), 1e-8);
	}

	@Test
	public void rejectsImpossibleEndpointsAfterDroppingEveryInterior() throws Throwable {
		try {
			BezierLoftAssembly.assemble(Arrays.asList(profile(0, 0), profile(0, 10), profile(1, 0)));
			fail("Must not return the valid intermediate prefix");
		} catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("restore the previous control-point configuration"));
		}
	}

	@Test
	public void globalFirstCapCollisionPrunesEvenWhenEverySegmentCanLoft() throws Throwable {
		List<Polygon> profiles = new java.util.ArrayList<>();
		Polygon square = profile(0, 0);
		for (int i = 0; i <= 8; i++) {
			double angle = i * Math.PI / 4 + (i == 8 ? Math.PI / 8 : 0);
			profiles.add(square.transformed(new Transform()
					.translate(20 * (1 - Math.cos(angle)), 0, 20 * Math.sin(angle)).rotY(Math.toDegrees(angle))));
		}
		java.util.ArrayList<Polygon> faces = new java.util.ArrayList<>();
		faces.addAll(eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil.triangulatePolygon(profiles.get(0).flipped()));
		faces.addAll(eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil.triangulatePolygon(profiles.get(8)));
		for (int i = 0; i < profiles.size() - 1; i++) {
			Loft.polygons(profiles.get(i), profiles.get(i + 1), Loft.Mode.OPTIMIZED);
			faces.addAll(LoftOptimized.sides(profiles.get(i), profiles.get(i + 1), Loft.SearchOptions.DEFAULT));
		}
		boolean crossesFirstCap = false;
		List<Polygon> firstCap = eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil
				.triangulatePolygon(profiles.get(0).flipped());
		List<Polygon> lastSides = LoftOptimized.sides(profiles.get(7), profiles.get(8), Loft.SearchOptions.DEFAULT);
		for (Polygon cap : firstCap)
			for (Polygon side : lastSides) {
				List<Vector3d> shared = new java.util.ArrayList<>();
				for (Vector3d a : cap.getPoints())
					for (Vector3d b : side.getPoints())
						if (TriangleIncidence.same(a, b))
							shared.add(a);
				crossesFirstCap |= TriangleIncidence.crosses(cap.getVertices(), side.getVertices(), shared)
						|| TriangleIncidence.crosses(side.getVertices(), cap.getVertices(), shared);
			}
		assertTrue("Nonadjacent final segment crosses the original first cap", crossesFirstCap);
		CSG crossing = new CSG().processPolygonsToTriangles(faces, CSG.VertexIndexing.EXACT);
		LoftTopology.validateClosedEdges(crossing);
		try {
			LoftGeometry.validateMesh(faces);
			fail("Closed segments cross the first cap after a full turn");
		} catch (IllegalArgumentException expected) {
		}
		BezierLoftAssembly.Result result = BezierLoftAssembly.assemble(profiles);
		assertTrue(result.indices.size() < profiles.size());
		valid(result, profiles);
	}

	@Test
	public void restrictedCandidatesKeepOriginalIndicesAndSeparateCacheKeys() throws Throwable {
		Polygon square = profile(0, 0);
		BezierLoft loft = BezierLoft.prepare(square, square, new Vector3d(0, 0, 0), new Vector3d(0, 0, 10),
				new Vector3d(0, 0, 20), new Vector3d(0, 0, 30), 5);
		List<Integer> candidates = new java.util.ArrayList<>(Arrays.asList(0, 2, 4));
		CSG restricted = loft.toCSG(candidates);
		candidates.clear();
		assertEquals(Arrays.asList(0, 2, 4), loft.getRetainedSectionIndices().get());
		assertEquals(5, loft.getSections().size());
		assertEquals(3, loft.getRetainedSections().get().size());
		CSG all = loft.toCSG();
		assertEquals(Arrays.asList(0, 1, 2, 3, 4), loft.getRetainedSectionIndices().get());
		assertTrue(all.getTriangles().length > restricted.getTriangles().length);
		assertEquals(all.getVolume(), restricted.getVolume(), 1e-8);
		for (List<Integer> invalid : Arrays.asList(Arrays.asList(1, 4), Arrays.asList(0, 3), Arrays.asList(0, 2, 2, 4),
				Arrays.asList(0, 3, 2, 4), Arrays.asList(0, 5, 4), Arrays.asList(0))) {
			try {
				loft.toCSG(invalid);
				fail("Invalid candidate list must not hit cached geometry");
			} catch (IllegalArgumentException expected) {
			}
		}
	}

	@Test
	public void validLoftKeepsAllStationsAndDefensiveCache() throws Throwable {
		Polygon square = profile(0, 0);
		BezierLoft loft = BezierLoft.prepare(square, square, new Vector3d(0, 0, 0), new Vector3d(0, 0, 10),
				new Vector3d(0, 0, 20), new Vector3d(0, 0, 30), 5);
		assertFalse(loft.getRetainedSections().isPresent());
		assertFalse(loft.getRetainedSectionIndices().isPresent());
		CSG first = loft.toCSG();
		assertEquals(Arrays.asList(0, 1, 2, 3, 4), loft.getRetainedSectionIndices().get());
		assertEquals(5, loft.getSectionCount());
		assertEquals(480, first.getVolume(), 1e-8);
		assertNotSame(first, loft.toCSG());
		assertTrue(Arrays.equals(first.getTriangles(), loft.toCSG().getTriangles()));
		double originalCoordinate = first.getVertices()[0];
		first.getVertices()[0] = 999;
		assertEquals(originalCoordinate, loft.toCSG().getVertices()[0], 0);
		loft.getRetainedSections().get().get(0).getPoints().get(0).x = 999;
		assertEquals(-2, loft.getRetainedSections().get().get(0).getPoints().get(0).x, 0);
		try {
			loft.getRetainedSectionIndices().get().clear();
			fail();
		} catch (UnsupportedOperationException expected) {
		}
	}
}
