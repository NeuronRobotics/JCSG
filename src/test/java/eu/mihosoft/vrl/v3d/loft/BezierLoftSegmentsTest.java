package eu.mihosoft.vrl.v3d.loft;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

public class BezierLoftSegmentsTest {
	private static Polygon square(double z) throws Throwable {
		return Polygon.fromPoints(Arrays.asList(new Vector3d(-2, -2, z), new Vector3d(2, -2, z), new Vector3d(2, 2, z),
				new Vector3d(-2, 2, z)));
	}

	/** Counts how many times a segment pair is lofted by recording the section scopes of Loft.polygons. */
	private static List<String> loftedSections(Runnable action) {
		List<String> sections = new ArrayList<>();
		try (LoftTiming.Session session = LoftTiming.listen(message -> {
			if (message.equals("BEGIN loft.sideGeneration mode=FAST"))
				sections.add(message);
		})) {
			action.run();
		}
		return sections;
	}

	private static void run(ThrowableAction action) {
		try {
			action.run();
		} catch (Throwable e) {
			throw new IllegalStateException(e);
		}
	}

	private interface ThrowableAction {
		void run() throws Throwable;
	}

	@Test
	public void repeatedRequestsForOneStationPairLoftItOnce() throws Throwable {
		BezierLoftSegments segments = new BezierLoftSegments(Arrays.asList(square(0), square(10)));
		List<String> sections = loftedSections(() -> run(() -> {
			segments.faces(0, 1);
			segments.faces(0, 1);
			segments.faces(0, 1);
		}));
		assertEquals("Only the first request may loft the pair", 1, sections.size());
	}

	@Test
	public void distinctStationPairsAreLoftedSeparately() throws Throwable {
		BezierLoftSegments segments = new BezierLoftSegments(Arrays.asList(square(0), square(10), square(20)));
		List<String> sections = loftedSections(() -> run(() -> {
			segments.faces(0, 1);
			segments.faces(1, 2);
			segments.faces(0, 2);
		}));
		assertEquals(3, sections.size());
	}

	@Test
	public void cachedFacesHaveTheSameGeometryAsAFreshLoft() throws Throwable {
		List<Polygon> world = Arrays.asList(square(0), square(10));
		BezierLoftSegments segments = new BezierLoftSegments(world);
		List<Polygon> cached = segments.faces(0, 1);
		List<Polygon> fresh = Loft.polygons(world.get(0), world.get(1), Loft.Mode.FAST).generatePolygonsFromMesh();
		assertEquals(fresh.size(), cached.size());
		for (int i = 0; i < fresh.size(); i++) {
			List<Vector3d> expected = fresh.get(i).getPoints(), actual = cached.get(i).getPoints();
			assertEquals(expected.size(), actual.size());
			for (int p = 0; p < expected.size(); p++)
				assertEquals(0, expected.get(p).minus(actual.get(p)).magnitude(), 0);
		}
	}

	@Test
	public void eachRequestReceivesItsOwnListOfTheCachedFaces() throws Throwable {
		BezierLoftSegments segments = new BezierLoftSegments(Arrays.asList(square(0), square(10)));
		List<Polygon> first = segments.faces(0, 1), second = segments.faces(0, 1);
		assertEquals(first.size(), second.size());
		assertNotSame("Callers may add or remove faces without touching the cache", first, second);
		first.clear();
		assertEquals("Clearing a returned list must not empty the cache", second.size(), segments.faces(0, 1).size());
	}

	@Test
	public void cachedFacesSurviveAFullAssembly() throws Throwable {
		List<Polygon> world = Arrays.asList(square(0), square(10), square(20));
		BezierLoftSegments segments = new BezierLoftSegments(world);
		List<Polygon> before = segments.faces(0, 2);
		List<Vector3d> points = new ArrayList<>(before.get(0).getPoints());
		BezierLoftAssembly.assemble(world);
		List<Polygon> after = segments.faces(0, 2);
		assertEquals(before.size(), after.size());
		for (int i = 0; i < points.size(); i++)
			assertEquals("Assembly must not rewrite cached polygons", 0,
					points.get(i).minus(after.get(0).getPoints().get(i)).magnitude(), 0);
	}
}
