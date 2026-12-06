package eu.mihosoft.vrl.v3d.loft;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.ArrayList;

import org.junit.Test;

import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

public class LoftBoundaryParametersTest {
	@Test
	public void ordinaryArcLengthParametersRemainUnchanged() {
		double[] knots = {0, 0.1, 0.3, 0.8, 1};
		double[] original = knots.clone();
		LoftBoundaryParameters.resolve(knots, 10);
		for (int i = 0; i < knots.length; i++)
			assertEquals(original[i], knots[i], 0);
	}

	@Test
	public void shortIntervalsRemainPositiveNormalizedAndRepresentableAcrossRatios() {
		for (double perimeter : new double[]{0.001, 1, 10, 1000}) {
			double[] knots = {0, 1e-12, 2e-12, 0.5, 1 - 1e-12, 1};
			LoftBoundaryParameters.resolve(knots, perimeter);
			assertEquals(0, knots[0], 0);
			assertEquals(1, knots[knots.length - 1], 0);
			for (int i = 1; i < knots.length; i++)
				assertTrue((knots[i] - knots[i - 1]) * perimeter > Math.sqrt(3) * Plane.getEPSILON());
		}
	}

	@Test(expected = IllegalArgumentException.class)
	public void impossibleResolutionIsRejected() {
		LoftBoundaryParameters.resolve(new double[]{0, 0.25, 0.5, 0.75, 1}, Plane.getEPSILON());
	}

	@Test
	public void cyclicIntervalDoesNotAccumulatePrefixRoundoff() {
		for (int count : new int[]{23, 100, 1024}) {
			double[] knots = new double[count + 1];
			for (int i = 0; i < count; i++)
				knots[i] = (double) i / (count - 1) * (1 - 1e-16);
			knots[count] = 1;
			LoftBoundaryParameters.resolve(knots, 100);
			for (int i = 1; i < knots.length; i++)
				assertTrue((knots[i] - knots[i - 1]) * 100 > Math.sqrt(3) * Plane.getEPSILON());
		}
	}

	@Test
	public void tinyIdenticalProfilesKeepAlreadyRepresentableCorrespondence() throws Throwable {
		double edge = 1.1 * Plane.getEPSILON();
		Polygon first = Polygon.fromPoints(new Vector3d(0, 0, 0), new Vector3d(edge, 0, 0), new Vector3d(edge, edge, 0),
				new Vector3d(0, edge, 0));
		Polygon second = first.transformed(new eu.mihosoft.vrl.v3d.Transform().translateZ(10));
		LoftSmoothRuled ruled = new LoftSmoothRuled(first, second, new Loft.SearchOptions(16, 65536, 32, 11, 1));
		assertEquals(4, ruled.first.getPoints().size());
		assertEquals(4, ruled.second.getPoints().size());
		for (Vector3d original : first.getPoints())
			assertTrue(containsExactly(ruled.first.getPoints(), original));
	}

	@Test
	public void shortOriginalCornersSurviveBothWindingsAndSmallerTargets() throws Throwable {
		for (boolean reverse : new boolean[]{false, true}) {
			for (double targetSize : new double[]{0.001, 1, 2, 5, 1000}) {
				List<Vector3d> points = new ArrayList<>(Arrays.asList(new Vector3d(0, 0, 0), new Vector3d(20, 0, 0),
						new Vector3d(20, 20, 0), new Vector3d(0, 20, 0), new Vector3d(1.1e-8, 1.1e-8, 0)));
				if (reverse)
					Collections.reverse(points);
				Polygon first = Polygon.fromPoints(points);
				Polygon second = Polygon.fromPoints(new Vector3d(0, 0, 10), new Vector3d(targetSize, 0, 10),
						new Vector3d(targetSize, targetSize, 10), new Vector3d(0, targetSize, 10));
				if (reverse)
					second = second.flipped();
				LoftSmoothRuled ruled = new LoftSmoothRuled(first, second,
						new Loft.SearchOptions(16, 65536, 32, 11, 1));
				for (Vector3d original : first.getPoints())
					assertTrue(containsExactly(ruled.first.getPoints(), original));
				for (Vector3d original : second.getPoints())
					assertTrue(containsExactly(ruled.second.getPoints(), original));
			}
		}
	}

	private static boolean containsExactly(List<Vector3d> points, Vector3d expected) {
		for (Vector3d point : points)
			if (point.x == expected.x && point.y == expected.y && point.z == expected.z)
				return true;
		return false;
	}
}
