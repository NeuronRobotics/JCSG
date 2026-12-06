package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Extrude;
import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LoftCorrespondenceTest {
	@Test
	public void collapsedIntermediateRowPreservesCorrespondence() throws Exception {
		Polygon a = contour(1.01 * Plane.getEPSILON(), 0);
		Polygon b = a.transformed(new Transform().rotZ(30).translateZ(2));
		LoftGeometry.validateContour(a);
		LoftGeometry.validateContour(b);
		assertEquals(4, a.getPoints().size());
		assertEquals(4, b.getPoints().size());
		List<Vector3d> middle = new ArrayList<>();
		for (int i = 0; i < a.getPoints().size(); i++)
			middle.add(a.getPoints().get(i).plus(b.getPoints().get(i)).times(0.5));
		assertTrue(middle.get(0).minus(middle.get(1)).magnitude() < Plane.getEPSILON());
		assertEquals("Polygon normalization removes the collapsed paired vertex", 3,
				Polygon.fromPoints(middle).getPoints().size());
		List<Polygon> sides = LoftSmoothRuled.bands(a, b, 2);
		assertEquals(14, sides.size());
		LoftGeometry.validateMesh(sides);
		sides.addAll(PolygonUtil.triangulatePolygon(a.flipped()));
		sides.addAll(PolygonUtil.triangulatePolygon(b));
		LoftTopology.validateClosedEdges(
				new CSG().processPolygonsToTriangles(new ArrayList<>(sides), CSG.VertexIndexing.EXACT));
	}

	@Test(expected = IllegalArgumentException.class)
	public void unequalEndpointContoursAreRejected() throws Exception {
		LoftSmoothRuled.bands(contour(2 * Plane.getEPSILON(), 0), contour(0, 2), 2);
	}

	@Test(expected = IllegalArgumentException.class)
	public void monotoneExtrudeRejectsShorterFirstContour() throws Exception {
		Extrude.monotoneExtrude(contour(0, 2), contour(2 * Plane.getEPSILON(), 0));
	}

	@Test(expected = IllegalArgumentException.class)
	public void monotoneExtrudeRejectsLongerFirstContour() throws Exception {
		Extrude.monotoneExtrude(contour(2 * Plane.getEPSILON(), 2), contour(0, 0));
	}

	@Test
	public void representableIntermediateRowsRetainAllCorrespondences() throws Exception {
		Polygon a = contour(4 * Plane.getEPSILON(), 0);
		Polygon b = contour(2 * Plane.getEPSILON(), 2);
		List<Polygon> sides = LoftSmoothRuled.bands(a, b, 2);
		assertEquals(16, sides.size());
		LoftGeometry.validateMesh(sides);
	}

	private static Polygon contour(double edge, double z) throws Exception {
		return Polygon.fromPoints(new Vector3d(0, 0, z), new Vector3d(edge, 0, z), new Vector3d(1, 1, z),
				new Vector3d(0, 1, z));
	}
}
