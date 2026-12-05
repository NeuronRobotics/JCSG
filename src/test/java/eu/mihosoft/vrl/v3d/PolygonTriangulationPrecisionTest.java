package eu.mihosoft.vrl.v3d;

import eu.mihosoft.vrl.v3d.loft.LoftTestArtifacts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil;

public class PolygonTriangulationPrecisionTest {
	@Test
	public void obliqueTriangulationPreservesOriginalBoundaryCoordinates() throws Exception {
		LoftTestArtifacts.beginCase(
				"PolygonTriangulationPrecisionTest/obliqueTriangulationPreservesOriginalBoundaryCoordinates");
		Polygon contour = LoftTestArtifacts.profile("l6")
				.transformed(new Transform().rotX(23).rotY(37).translateX(0.123));
		List<Vector3d> original = contour.getPoints();
		List<Polygon> triangles = PolygonUtil.triangulatePolygon(contour);
		assertEquals(original.size() - 2, triangles.size());
		for (Polygon triangle : triangles) {
			assertTrue(triangle.getPlane().getNormal().dot(contour.getPlane().getNormal()) > 0);
			for (Vector3d point : triangle.getPoints()) {
				boolean found = false;
				for (Vector3d source : original)
					found |= point.x == source.x && point.y == source.y && point.z == source.z;
				assertTrue("Triangulation must preserve boundary coordinates without a transform round trip", found);
			}
		}
	}

	@Test
	public void smallValidLoftRetainsItsBoundaryVertices() throws Throwable {
		LoftTestArtifacts.beginCase("PolygonTriangulationPrecisionTest/smallValidLoftRetainsItsBoundaryVertices");
		double size = 0.00001;
		Polygon bottom = LoftTestArtifacts.profile("square4").transformed(new Transform().scale(size / 4));
		CSG solid = LoftTestArtifacts.loft(
				"PolygonTriangulationPrecisionTest/smallValidLoftRetainsItsBoundaryVertices/default", bottom,
				bottom.transformed(new Transform().translateZ(2 * size)));
		assertEquals(2 * size * size * size, solid.getVolume(), 1e-22);
	}

	@Test
	public void collinearBoundaryVerticesAndWindingSurviveObliqueTriangulation() throws Exception {
		LoftTestArtifacts.beginCase(
				"PolygonTriangulationPrecisionTest/collinearBoundaryVerticesAndWindingSurviveObliqueTriangulation");
		Polygon contour = LoftTestArtifacts.profile("square-subdivided6")
				.transformed(new Transform().rotX(71).rotZ(19).translateY(13));
		for (Polygon input : Arrays.asList(contour, contour.flipped())) {
			ArrayList<Polygon> triangles = PolygonUtil.triangulatePolygon(input);
			CSG indexed = new CSG().processPolygonsToTriangles(triangles, CSG.VertexIndexing.EXACT);
			assertEquals(6L, indexed.getVertCount());
			assertEquals(4L, indexed.getTriCount());
			double area = 0;
			for (Polygon triangle : triangles) {
				assertTrue(triangle.getPlane().getNormal().dot(input.getPlane().getNormal()) > 0);
				List<Vector3d> points = triangle.getPoints();
				area += points.get(1).minus(points.get(0)).cross(points.get(2).minus(points.get(0))).magnitude() / 2;
			}
			assertEquals(16, area, 1e-10);
		}
	}
}
