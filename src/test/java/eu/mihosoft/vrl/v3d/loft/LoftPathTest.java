package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.Test;

import com.neuronrobotics.manifold3d.CSGManifold3d;
import eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil;

public class LoftPathTest {
	@Test
	public void earlyContourClosureCanProduceAValidEmbeddedPrism() throws Throwable {
		LoftTestArtifacts.beginCase("LoftPathTest/earlyContourClosureCanProduceAValidEmbeddedPrism");
		Polygon bottom = LoftTestArtifacts.profile("triangle3");
		Polygon top = LoftTestArtifacts.profile("triangle-subdivided4").transformed(new Transform().translateZ(3));
		Optional<List<Polygon>> path = LoftOptimized.path(bottom.getPoints(), top.getPoints(), 0, 0, 4,
				LoftOptimized.ClosingPolicy.UNRESTRICTED);
		assertTrue("A valid ribbon must not be excluded solely because one contour closes earlier", path.isPresent());
		LoftGeometry.validateMesh(path.get());
		ArrayList<Polygon> faces = new ArrayList<>(path.get());
		faces.addAll(PolygonUtil.triangulatePolygon(bottom.flipped()));
		faces.addAll(PolygonUtil.triangulatePolygon(top));
		CSG mesh = new CSG().processPolygonsToTriangles(faces, CSG.VertexIndexing.EXACT);
		LoftTopology.validateClosedEdges(mesh);
		CSGManifold3d manifold = new CSGManifold3d();
		try {
			assertEquals(1.5, manifold.calculateAreaAndSurfaceArea(mesh).getVolume(), 1e-10);
		} finally {
			manifold.close();
		}
		LoftTestArtifacts.export("LoftPathTest/earlyContourClosureCanProduceAValidEmbeddedPrism/default", mesh);
	}
}
