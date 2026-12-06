package eu.mihosoft.vrl.v3d;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

import eu.mihosoft.vrl.v3d.loft.BezierLoft;
import javafx.scene.shape.TriangleMesh;

public class ExportGeometryIsolationTest {
	@Test
	public void threeMfPreservesRenderedLoft() throws Throwable {
		for (boolean repair : new boolean[]{false, true}) {
			withRenderedLoft((solid, path) -> {
				CSG.toThreeMF(Collections.singletonList(solid), repair, path);
				List<CSG> loaded = CSG.fromThreeMF(path);
				assertEquals(1, loaded.size());
				assertEquals(solid.getVolume(), loaded.get(0).getVolume(), 1e-6);
				loaded.get(0).makeManifold(false);
			});
		}
	}

	@Test
	public void stlStringPreservesRenderedLoft() throws Throwable {
		for (boolean repair : new boolean[]{false, true}) {
			withRenderedLoft((solid, path) -> {
				Files.write(path, solid.toStlString(repair).getBytes(StandardCharsets.UTF_8));
				CSG loaded = STL.file(path);
				assertEquals(solid.getVolume(), loaded.getVolume(), 1e-6);
				loaded.makeManifold(false);
			});
		}
	}

	@Test
	public void objPreservesRenderedLoft() throws Throwable {
		for (boolean repair : new boolean[]{false, true}) {
			withRenderedLoft((solid, path) -> {
				String obj = solid.toObjString(repair);
				int vertices = 0;
				int faces = 0;
				for (String line : obj.split("\\n")) {
					if (line.startsWith("v "))
						vertices++;
					if (line.startsWith("f ")) {
						faces++;
						String[] indices = line.substring(2).split(" ");
						assertEquals(3, indices.length);
						for (String index : indices) {
							int value = Integer.parseInt(index);
							assertTrue(value > 0 && value <= vertices);
						}
					}
				}
				assertTrue(vertices >= 4);
				assertTrue(faces >= 4);
			});
		}
	}

	@Test
	public void stlFilePreservesRenderedLoft() throws Throwable {
		withRenderedLoft((solid, path) -> {
			solid.toStl(path);
			assertEquals(solid.getVolume(), STL.file(path).getVolume(), 1e-6);
		});
	}

	private interface Export {
		void write(CSG solid, Path path) throws Throwable;
	}

	private static void withRenderedLoft(Export export) throws Throwable {
		CSG.OptType previous = new CSG().getOptType();
		Path path = Files.createTempFile("loft-export-", ".mesh");
		try {
			CSG.setDefaultOptType(CSG.OptType.Manifold3d);
			Polygon square = Polygon.fromPoints(new Vector3d(-2, -2, 0), new Vector3d(2, -2, 0), new Vector3d(2, 2, 0),
					new Vector3d(-2, 2, 0));
			CSG solid = BezierLoft.prepare(square, square, new Vector3d(0, 0, 0), new Vector3d(0, 0, 10),
					new Vector3d(0, 0, 20), new Vector3d(0, 0, 30), 5).toCSG();
			TriangleMesh mesh = (TriangleMesh) solid.getMesh().getMesh();
			double[] vertices = solid.getVertices();
			long[] triangles = solid.getTriangles();
			double[] originalVertices = vertices.clone();
			long[] originalTriangles = triangles.clone();
			float[] points = mesh.getPoints().toArray(null);
			int[] faces = mesh.getFaces().toArray(null);
			export.write(solid, path);
			assertTrue("export must preserve source vertex values and order",
					Arrays.equals(originalVertices, solid.getVertices()));
			assertTrue("export must preserve source triangle values and order",
					Arrays.equals(originalTriangles, solid.getTriangles()));
			assertSame("export must preserve source vertex array", vertices, solid.getVertices());
			assertSame("export must preserve source triangle array", triangles, solid.getTriangles());
			assertTrue(Arrays.equals(points, mesh.getPoints().toArray(null)));
			assertTrue(Arrays.equals(faces, mesh.getFaces().toArray(null)));
		} finally {
			CSG.setDefaultOptType(previous);
			Files.deleteIfExists(path);
		}
	}
}
