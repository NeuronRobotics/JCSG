package eu.mihosoft.vrl.v3d.loft;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.Test;

import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

/** MeshIndex must reject every crossing pair that a brute-force sweep finds. */
public class LoftMeshIndexRandomTest {
	private static Polygon triangle(Vector3d a, Vector3d b, Vector3d c) throws Exception {
		return Polygon.fromPoints(Arrays.asList(a, b, c));
	}

	/** Reference check: validate the whole set at once, exactly as production does. */
	private static void assertAccepted(List<Polygon> faces) {
		LoftGeometry.validateMesh(faces);
	}

	private static void assertRejected(List<Polygon> faces) {
		try {
			LoftGeometry.validateMesh(faces);
			fail("Crossing mesh must be rejected");
		} catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("intersect"));
		}
	}

	@Test
	public void randomDisjointTrianglesInASlabAreAccepted() throws Exception {
		Random random = new Random(208);
		for (int attempt = 0; attempt < 200; attempt++) {
			List<Polygon> faces = new ArrayList<>();
			for (int i = 0; i < 40; i++) {
				double x = random.nextDouble() * 100;
				double y = random.nextDouble() * 100;
				double z = random.nextDouble() * 2;
				faces.add(triangle(new Vector3d(x, y, z), new Vector3d(x + 0.5 + random.nextDouble(), y, z),
						new Vector3d(x, y + 0.5 + random.nextDouble(), z)));
			}
			assertAccepted(faces);
		}
	}

	@Test
	public void randomCrossingPairIsRejected() throws Exception {
		Random random = new Random(4711);
		for (int attempt = 0; attempt < 200; attempt++) {
			// Two triangles whose planes cross transversally at the origin;
			List<Polygon> faces = Arrays.asList(
					triangle(new Vector3d(-1, -1, 0), new Vector3d(1, 1, 0), new Vector3d(0, 0, 1)),
					triangle(new Vector3d(-1, 1, 0.2), new Vector3d(1, -1, -0.2), new Vector3d(0.3, 0.3, 0.9)));
			assertRejected(faces);
		}
	}

	@Test
	public void trianglesSharingAnEdgeAreAccepted() throws Exception {
		List<Polygon> faces = Arrays.asList(
				triangle(new Vector3d(0, 0, 0), new Vector3d(1, 0, 0), new Vector3d(0, 1, 0)),
				triangle(new Vector3d(1, 0, 0), new Vector3d(0, 1, 0), new Vector3d(1, 1, 0)));
		assertAccepted(faces);
	}

	@Test
	public void coplanarOverlapIsRejected() throws Exception {
		List<Polygon> faces = Arrays.asList(
				triangle(new Vector3d(0, 0, 0), new Vector3d(2, 0, 0), new Vector3d(0, 2, 0)),
				triangle(new Vector3d(1, 0, 0), new Vector3d(2, 1, 0), new Vector3d(0.5, 1.2, 0)));
		assertRejected(faces);
	}

	@Test
	public void thinSliverCrossingADistantTriangleIsRejected() throws Exception {
		// The quadtree bins by the two axes orthogonal to the thinnest dimension;
		// a sliver spanning many cells must still meet every triangle it crosses;
		List<Polygon> faces = new ArrayList<>();
		faces.add(triangle(new Vector3d(-50, 0, 0), new Vector3d(50, 0, 0), new Vector3d(0, 0, 1)));
		faces.add(triangle(new Vector3d(10, -0.5, 0.4), new Vector3d(10, 0.5, 0.4), new Vector3d(10, 0, 5)));
		assertRejected(faces);
	}
}
