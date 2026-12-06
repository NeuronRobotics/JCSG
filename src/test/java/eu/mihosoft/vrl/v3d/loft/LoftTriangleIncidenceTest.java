package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.fail;

public class LoftTriangleIncidenceTest {
	@Test
	public void acceptsSkinnyFacesSharingOnlyAnExactVertex() throws Exception {
		accept(triangle(11.968909629887890, 24.889387538053054, 29.135378625967682, 11.968909636743634,
				24.889387437426816, 29.135378637881217, 10.999999950072237, 24.999999948370842, 19.999998092651367),
				triangle(11.925655786590600, 25.618871530959243, 29.047738778066403, 10.999999950072237,
						24.999999948370842, 19.999998092651367, 10.999999952456356, 24.999999999841098,
						19.999998092651367));
	}

	@Test
	public void acceptsDisjointFacesCloserThanModelResolution() throws Exception {
		accept(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(1, -1e-9, 0, 1, -1e-9, 1, 2, -1e-9, 1));
	}

	@Test
	public void rejectsPiercingJustInsideAnEdge() throws Exception {
		reject(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(1, 1e-9, -1, 1, 1e-9, 1, 1.5, 1e-9, 1));
	}

	@Test
	public void rejectsContactOnEdgeInterior() throws Exception {
		reject(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(1, 0, 0, 1, -1, 1, 2, -1, 1));
	}

	@Test
	public void rejectsCoplanarCrossingWithNoContainedVertices() throws Exception {
		reject(triangle(-2, -1, 0, 2, -1, 0, 0, 2, 0), triangle(-2, 1, 0, 2, 1, 0, 0, -2, 0));
	}

	@Test
	public void rejectsTinyOverlapBesideSharedVertex() throws Exception {
		reject(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(0, 0, 0, 1, 1e-9, 0, 1, -1, 0));
	}

	@Test
	public void rejectsCoplanarOverlapWithinModelResolution() throws Exception {
		reject(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(0, 0, 1e-9, 2, 0, 1e-9, 0, 2, 1e-9));
	}

	@Test
	public void acceptsParallelFacesBeyondModelResolution() throws Exception {
		accept(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(0, 0, 1e-7, 2, 0, 1e-7, 0, 2, 1e-7));
	}

	@Test
	public void incidenceIsStableAcrossSupportedScales() throws Exception {
		for (double scale : new double[]{1e-3, 1, 1e6}) {
			Polygon base = scaled(scale, 0, 0, 0, 2, 0, 0, 0, 2, 0);
			accept(base, scaled(scale, 2, 0, 0, 0, 2, 0, 2, 2, 0));
			accept(base, scaled(scale, 2, 0, 0, 0, 0, 0, 0, 0, 2));
			accept(base, scaled(scale, 0, 0, 0, -2, 0, 1, 0, -2, 1));
			reject(base, scaled(scale, 1, .25, -1, 1, .25, 1, 1.5, .25, 1));
			reject(base, scaled(scale, .25, .25, 0, .5, .25, 0, .25, .5, 0));
		}
	}

	private static Polygon scaled(double scale, double... xyz) throws Exception {
		double[] points = xyz.clone();
		for (int i = 0; i < points.length; i++)
			points[i] *= scale;
		return triangle(points);
	}

	private static void accept(Polygon a, Polygon b) throws Exception {
		checkPermutations(a, b, false);
	}

	private static void reject(Polygon a, Polygon b) throws Exception {
		checkPermutations(a, b, true);
	}

	private static void checkPermutations(Polygon a, Polygon b, boolean rejected) throws Exception {
		for (Polygon first : permutations(a))
			for (Polygon second : permutations(b)) {
				check(first, second, rejected);
				check(second, first, rejected);
			}
	}

	private static List<Polygon> permutations(Polygon p) throws Exception {
		List<Polygon> result = new ArrayList<>();
		List<Vector3d> v = p.getPoints();
		for (int i = 0; i < 3; i++) {
			result.add(Polygon.fromPoints(v.get(i), v.get((i + 1) % 3), v.get((i + 2) % 3)));
			result.add(Polygon.fromPoints(v.get(i), v.get((i + 2) % 3), v.get((i + 1) % 3)));
		}
		return result;
	}

	private static void check(Polygon a, Polygon b, boolean rejected) {
		try {
			LoftGeometry.validateMesh(Arrays.asList(a, b));
			if (rejected)
				fail("Intersection must be rejected");
		} catch (IllegalArgumentException failure) {
			if (!rejected)
				throw failure;
		}
	}

	private static Polygon triangle(double... xyz) throws Exception {
		return Polygon.fromPoints(new Vector3d(xyz[0], xyz[1], xyz[2]), new Vector3d(xyz[3], xyz[4], xyz[5]),
				new Vector3d(xyz[6], xyz[7], xyz[8]));
	}
}
