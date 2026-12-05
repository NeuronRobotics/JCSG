package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import org.junit.Test;
import static org.junit.Assert.*;

public class BezierLoftContactFrameTest {
	private static Polygon profile() throws Throwable {
		return Polygon.fromPoints(new Vector3d(2, 1, 0), new Vector3d(4, 1, 0), new Vector3d(4, 2, 0),
				new Vector3d(2, 2, 0));
	}

	@Test
	public void preservesCollectionOffsetsAndContactRoll() throws Throwable {
		Transform first = new Transform().rotZ(30).translate(20, 30, 40);
		Transform second = new Transform().rotZ(60);
		Vector3d start = new Vector3d(10, 20, 0), end = new Vector3d(10, 20, 30);
		BezierLoft loft = BezierLoft.prepare(profile(), profile(), start, new Vector3d(10, 20, 10),
				new Vector3d(10, 20, 20), end, 5, 0.1, first, second);
		assertEndpoint(profile(), first, start, loft.getSections().get(0));
		assertEndpoint(profile(), second, end, loft.getSections().get(4));
		assertTrue(loft.toCSG().getVolume() > 0);
	}

	@Test
	public void acceptsOppositeContactNormal() throws Throwable {
		Transform opposite = new Transform().rotX(180);
		BezierLoft loft = BezierLoft.prepare(profile(), profile(), new Vector3d(0, 0, 0), new Vector3d(0, 0, 10),
				new Vector3d(0, 0, 20), new Vector3d(0, 0, 30), 5, 0.1, opposite, opposite);
		assertEndpoint(profile(), opposite, new Vector3d(0, 0, 0), loft.getSections().get(0));
		assertEndpoint(profile(), opposite, new Vector3d(0, 0, 30), loft.getSections().get(4));
		assertEquals(3, loft.getSections().get(2).getBounds().getCenterX(), 1e-8);
		assertEquals(-1.5, loft.getSections().get(2).getBounds().getCenterY(), 1e-8);
		assertEquals(60, loft.toCSG().getVolume(), 1e-6);
	}

	@Test
	public void opposingContactFacesKeepTheirWorldPositions() throws Throwable {
		Transform first = new Transform(), second = new Transform().rotX(180);
		Vector3d end = new Vector3d(0, 0, 30);
		BezierLoft loft = BezierLoft.prepare(profile(), profile(), new Vector3d(0, 0, 0), new Vector3d(0, 0, 10),
				new Vector3d(0, 0, 20), end, 5, 0.1, first, second);
		assertEndpoint(profile(), first, new Vector3d(0, 0, 0), loft.getSections().get(0));
		assertEndpoint(profile(), second, end, loft.getSections().get(4));
		assertEquals(60, loft.toCSG().getVolume(), 1e-6);
	}

	@Test(expected = IllegalArgumentException.class)
	public void rejectsNonNormalEndpointTangent() throws Throwable {
		BezierLoft.prepare(profile(), profile(), new Vector3d(0, 0, 0), new Vector3d(1, 0, 10), new Vector3d(0, 0, 20),
				new Vector3d(0, 0, 30), 5, 0.1, new Transform(), new Transform());
	}

	@Test
	public void curvedPathRetainsOffsetEndpoints() throws Throwable {
		Vector3d start = new Vector3d(0, 0, 0), end = new Vector3d(40, 20, 90);
		Transform frame = new Transform().rotZ(25);
		BezierLoft loft = BezierLoft.prepare(profile(), profile(), start, new Vector3d(0, 0, 30),
				new Vector3d(40, 20, 60), end, 12, 0.1, frame, frame);
		assertEndpoint(profile(), frame, start, loft.getSections().get(0));
		assertEndpoint(profile(), frame, end, loft.getSections().get(11));
		assertTrue(loft.toCSG().getVolume() > 0);
	}

	private static void assertEndpoint(Polygon source, Transform frame, Vector3d center, Polygon actual) {
		Vector3d origin = new Vector3d(0, 0, 0).transformed(frame);
		for (Vector3d point : source.getPoints()) {
			Vector3d expected = point.transformed(frame).minus(origin).plus(center);
			double nearest = Double.POSITIVE_INFINITY;
			for (Vector3d candidate : actual.getPoints())
				nearest = Math.min(nearest, expected.minus(candidate).magnitude());
			assertEquals(0, nearest, 1e-8);
		}
	}
}
