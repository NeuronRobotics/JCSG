package eu.mihosoft.vrl.v3d;

import eu.mihosoft.vrl.v3d.loft.LoftTestArtifacts;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PlanePrecisionTest {
	@Test
	public void narrowTriangleNormalRemainsPerpendicularToItsEdges() throws Exception {
		Polygon triangle = Polygon.fromPoints(new Vector3d(2.45692878089645, 2.6850836677727004, 6),
				new Vector3d(2.4653085433448254, 2.680600997795453, 6), new Vector3d(1, 2.600616479383869, 0));
		for (Vector3d point : triangle.getPoints()) {
			double distance = triangle.getPlane().getNormal().dot(point.minus(triangle.getPoints().get(0)));
			assertEquals(0, distance, 2e-15);
		}
	}

	@Test
	public void concavePlaneNormalSurvivesLargeTranslationAndReversedWinding() throws Exception {
		Polygon original = LoftTestArtifacts.profile("l6").transformed(new Transform().rotX(23).rotY(37));
		Polygon translated = original.transformed(new Transform().translate(1e6, -2e6, 3e6));
		assertEquals(1, original.getPlane().getNormal().dot(translated.getPlane().getNormal()), 1e-12);
		assertEquals(-1, original.getPlane().getNormal().dot(translated.flipped().getPlane().getNormal()), 1e-12);
	}
}
