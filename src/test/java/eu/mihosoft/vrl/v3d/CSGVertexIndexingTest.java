package eu.mihosoft.vrl.v3d;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;

import org.junit.Test;

public class CSGVertexIndexingTest {
	@Test
	public void exactIndexingPreservesCloseButDistinctPositions() throws Exception {
		ArrayList<Polygon> faces = faces();
		CSG mesh = new CSG().processPolygonsToTriangles(faces, CSG.VertexIndexing.EXACT);
		assertEquals(6L, mesh.getVertCount());
		assertEquals(2L, mesh.getTriCount());
		assertEquals(0.00001, mesh.getVertex_Z(3), 0);
	}

	@Test
	public void defaultConstructionUsesContactDistancePolicy() throws Exception {
		CSG implicit = new CSG(faces());
		CSG explicit = new CSG().processPolygonsToTriangles(faces(), CSG.VertexIndexing.CONTACT_DISTANCE);
		assertEquals(3L, implicit.getVertCount());
		assertTrue(Arrays.equals(implicit.getVertices(), explicit.getVertices()));
		assertTrue(Arrays.equals(implicit.getTriangles(), explicit.getTriangles()));
	}

	@Test
	public void exactIndexingTreatsSignedZeroAsOnePosition() throws Exception {
		ArrayList<Polygon> faces = new ArrayList<>();
		faces.add(Polygon.fromPoints(new Vector3d(0, 0, 0), new Vector3d(1, 0, 0), new Vector3d(0, 1, 0)));
		faces.add(
				Polygon.fromPoints(new Vector3d(-0.0, -0.0, -0.0), new Vector3d(0, 0, 1), new Vector3d(1, -0.0, -0.0)));
		CSG mesh = new CSG().processPolygonsToTriangles(faces, CSG.VertexIndexing.EXACT);
		assertEquals(4L, mesh.getVertCount());
		assertEquals(2L, mesh.getTriCount());
	}

	private static ArrayList<Polygon> faces() throws ColinearPointsException {
		ArrayList<Polygon> faces = new ArrayList<>();
		for (double z : new double[]{0, 0.00001})
			faces.add(Polygon.fromPoints(new Vector3d(0, 0, z), new Vector3d(1, 0, z), new Vector3d(0, 1, z)));
		return faces;
	}
}
