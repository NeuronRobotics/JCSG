package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Extrude;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class LoftSearchTest {
	private static Polygon lShape(int shift, boolean reverse) throws ColinearPointsException {
		List<Vector3d> points = new ArrayList<>(LoftTestArtifacts.profile("l6").getPoints());
		Collections.rotate(points, shift);
		if (reverse)
			Collections.reverse(points);
		return Polygon.fromPoints(points);
	}

	private static Polygon oval(int count, int shift, double dx, double z) throws ColinearPointsException {
		List<Vector3d> points = new ArrayList<>(LoftTestArtifacts.profile("oval" + count)
				.transformed(new Transform().translate(1 + dx, 2, z)).getPoints());
		Collections.rotate(points, shift);
		return Polygon.fromPoints(points);
	}

	@Test
	public void equalCountUsesMonotoneExtrudeSidePairsAfterCyclicRemapping() throws Throwable {
		LoftTestArtifacts.beginCase("LoftSearchTest/equalCountUsesMonotoneExtrudeSidePairsAfterCyclicRemapping");
		Polygon a = oval(12, 0, 0, 0), b = oval(12, 5, 0, 6);
		List<Polygon> sides = LoftOptimized.sides(a, b, Loft.SearchOptions.DEFAULT);
		ArrayList<Polygon> closed = new ArrayList<>(sides);
		closed.addAll(eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil.triangulatePolygon(a.flipped()));
		closed.addAll(eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil.triangulatePolygon(b.clone()));
		CSG mesh = new CSG().processPolygonsToTriangles(closed, CSG.VertexIndexing.EXACT);
		LoftTopology.validateClosedEdges(mesh);
		LoftTestArtifacts.export("LoftSearchTest/equalCountUsesMonotoneExtrudeSidePairsAfterCyclicRemapping/default",
				mesh);
		List<Polygon> expected = Extrude.monotoneExtrude(oval(12, 0, 0, 6), a);
		assertEquals(expected.size(), sides.size());
		for (Polygon triangle : expected) {
			boolean found = false;
			for (Polygon actual : sides) {
				boolean matches = true;
				for (Vector3d point : triangle.getPoints())
					if (!contains(Collections.singletonList(actual), point))
						matches = false;
				if (matches)
					found = true;
			}
			assertTrue("Monotone extrusion triangle missing", found);
		}
	}

	@Test
	public void optimizedIsInvariantUnderAllLAnchorsAndOvalRelabelling() throws Throwable {
		LoftTestArtifacts.beginCase("LoftSearchTest/optimizedIsInvariantUnderAllLAnchorsAndOvalRelabelling");
		for (double dx : new double[]{-1, 0, 1}) {
			double expected = LoftTestArtifacts
					.loft("LoftSearchTest/optimizedIsInvariantUnderAllLAnchorsAndOvalRelabelling/1" + "-dx=" + dx,
							lShape(0, false), oval(20, 0, dx, 6), Loft.Mode.OPTIMIZED)
					.getVolume();
			for (int anchor = 0; anchor < 6; anchor++) {
				for (int shift : new int[]{0, 7, 19}) {
					for (boolean reverse : new boolean[]{false, true}) {
						Polygon a = lShape(anchor, reverse), b = oval(20, shift, dx, 6);
						if (reverse)
							b = b.flipped();
						CSG mesh = LoftTestArtifacts.loft(
								"LoftSearchTest/optimizedIsInvariantUnderAllLAnchorsAndOvalRelabelling/2" + "-dx=" + dx
										+ "-anchor=" + anchor + "-shift=" + shift + "-reverse=" + reverse,
								a, b, Loft.Mode.OPTIMIZED);
						assertEquals(expected, mesh.getVolume(), 1e-6);
						LoftTopology.validateClosedEdges(mesh);
						assertOriginalVertices(mesh, a, b);
					}
				}
			}
		}
	}

	@Test
	public void bothModesPreserveAnalyticPrism() throws Throwable {
		LoftTestArtifacts.beginCase("LoftSearchTest/bothModesPreserveAnalyticPrism");
		Polygon a = LoftTestArtifacts.profile("square4");
		Polygon b = a.transformed(new Transform().translateZ(3));
		for (Loft.Mode mode : Loft.Mode.values()) {
			CSG mesh = LoftTestArtifacts.loft("LoftSearchTest/bothModesPreserveAnalyticPrism/1" + "-mode=" + mode, a, b,
					mode);
			assertEquals(48, mesh.getVolume(), 1e-6);
			assertEquals(80, mesh.getSurfaceArea(), 1e-6);
			assertOriginalVertices(mesh, a, b, mode != Loft.Mode.SMOOTH_RULED);
		}
	}

	@Test
	public void forcedBandedSearchPreservesLargeUnequalContours() throws Throwable {
		LoftTestArtifacts.beginCase("LoftSearchTest/forcedBandedSearchPreservesLargeUnequalContours");
		Polygon a = oval(96, 0, 0, 0), b = oval(128, 31, 0, 6);
		CSG banded = LoftTestArtifacts.loft("LoftSearchTest/forcedBandedSearchPreservesLargeUnequalContours/1", a, b,
				Loft.Mode.OPTIMIZED, new Loft.SearchOptions(4, 1, 4));
		assertTrue(banded.getVolume() > 0);
		LoftTopology.validateClosedEdges(banded);
		assertOriginalVertices(banded, a, b);
		LoftGeometry.validateMesh(banded.getPolygons());
	}

	@Test
	public void highlyNonuniformBoundarySamplingPreservesAnalyticPrism() throws Throwable {
		LoftTestArtifacts.beginCase("LoftSearchTest/highlyNonuniformBoundarySamplingPreservesAnalyticPrism");
		Polygon bottom = LoftTestArtifacts.profile("square4");
		List<Vector3d> sampled = new ArrayList<>(
				LoftTestArtifacts.profile("dense-edge104").transformed(new Transform().translateZ(3)).getPoints());
		Collections.rotate(sampled, 43);
		CSG mesh = LoftTestArtifacts.loft("LoftSearchTest/highlyNonuniformBoundarySamplingPreservesAnalyticPrism/1",
				bottom, Polygon.fromPoints(sampled), Loft.Mode.OPTIMIZED);
		assertEquals(48, mesh.getVolume(), 1e-8);
		assertEquals(80, mesh.getSurfaceArea(), 1e-8);
		LoftTopology.validateClosedEdges(mesh);
	}

	@Test
	public void fullGridAndBandedSearchRetainRawBoundaryVertices() throws Throwable {
		LoftTestArtifacts.beginCase("LoftSearchTest/fullGridAndBandedSearchRetainRawBoundaryVertices");
		Polygon a = lShape(3, false), b = oval(20, 9, 0, 6);
		int optionIndex = 0;
		for (Loft.SearchOptions options : new Loft.SearchOptions[]{new Loft.SearchOptions(16, 65536, 32),
				new Loft.SearchOptions(16, 1, 1)}) {
			List<Polygon> sides = LoftOptimized.sides(a, b, options);
			assertEquals(a.getPoints().size() + b.getPoints().size(), sides.size());
			LoftGeometry.validateMesh(sides);
			ArrayList<Polygon> closed = new ArrayList<>(sides);
			closed.addAll(eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil.triangulatePolygon(a.flipped()));
			closed.addAll(eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil.triangulatePolygon(b.clone()));
			CSG mesh = new CSG().processPolygonsToTriangles(closed, CSG.VertexIndexing.EXACT);
			LoftTopology.validateClosedEdges(mesh);
			LoftTestArtifacts.export(
					"LoftSearchTest/fullGridAndBandedSearchRetainRawBoundaryVertices/options=" + optionIndex++, mesh);
			for (Vector3d point : a.getPoints())
				assertTrue(contains(sides, point));
			for (Vector3d point : b.getPoints())
				assertTrue(contains(sides, point));
		}
	}

	@Test
	public void rejectsInvalidExplicitBudgets() {
		LoftTestArtifacts.beginCase("LoftSearchTest/rejectsInvalidExplicitBudgets");
		for (int[] budget : new int[][]{{0, 1, 1}, {1, 0, 1}, {1, 1, 0}, {1, 1, Integer.MAX_VALUE}}) {
			try {
				new Loft.SearchOptions(budget[0], budget[1], budget[2]);
				fail("Invalid budget accepted");
			} catch (IllegalArgumentException expected) {
			}
		}
	}

	private static boolean contains(List<Polygon> polygons, Vector3d point) {
		for (Polygon polygon : polygons)
			for (Vector3d p : polygon.getPoints())
				if (same(p, point))
					return true;
		return false;
	}

	private static boolean same(Vector3d a, Vector3d b) {
		return a.x == b.x && a.y == b.y && a.z == b.z;
	}

	private static void assertOriginalVertices(CSG mesh, Polygon a, Polygon b) {
		assertOriginalVertices(mesh, a, b, true);
	}

	private static void assertOriginalVertices(CSG mesh, Polygon a, Polygon b, boolean onlyOriginals) {
		List<Vector3d> originals = new ArrayList<>(a.getPoints());
		originals.addAll(b.getPoints());
		double[] vertices = mesh.getVertices();
		if (onlyOriginals)
			assertEquals(originals.size() * 3, vertices.length);
		for (Vector3d point : originals) {
			boolean found = false;
			for (int i = 0; i < vertices.length; i += 3)
				if (same(point, new Vector3d(vertices[i], vertices[i + 1], vertices[i + 2])))
					found = true;
			assertTrue("Original boundary vertex missing", found);
		}
	}
}
