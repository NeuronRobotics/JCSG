package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LoftContourRefinementTest {
	@Test
	public void boundedContourSamplingReducesActualDiagonalCreases() throws Throwable {
		LoftTestArtifacts.beginCase("LoftContourRefinementTest/comparisons");
		for (String profile : new String[]{"oval20", "oval1024", "u-top"}) {
			Polygon a = LoftTestArtifacts.profile(profile.equals("u-top") ? "u-bottom" : "l6");
			Polygon b = LoftTestArtifacts.profile(profile).transformed(new Transform().translate(1, 2, 6));
			double priorAngle = 0;
			int priorKnots = 0;
			for (int h : new int[]{16, 32, 64}) {
				Loft.SearchOptions options = new Loft.SearchOptions(16, 65536, 32, h, h == 16 ? 1 : 128);
				long start = System.nanoTime();
				LoftSmoothRuled ruled = new LoftSmoothRuled(a, b, options);
				double angle = LoftSmoothRuledTest.maxDiagonalAngle(ruled.sides);
				int knots = ruled.first.getPoints().size();
				if (h == 16) {
					priorAngle = angle;
					priorKnots = knots;
				} else {
					assertTrue("Actual crease improvement: " + profile,
							angle < priorAngle * (profile.equals("oval1024") ? .6 : .5));
					assertTrue(knots <= priorKnots + 128);
				}
				LoftSmoothRuledTest.assertBoundary(a, ruled.first);
				LoftSmoothRuledTest.assertBoundary(b, ruled.second);
				long publicStart = System.nanoTime();
				CSG mesh = Loft.polygons(a, b, Loft.Mode.SMOOTH_RULED, options);
				long publicMillis = (System.nanoTime() - publicStart) / 1000000;
				long millis = (System.nanoTime() - start) / 1000000;
				LoftTopology.validateClosedEdges(mesh);
				if (!profile.equals("oval1024"))
					LoftGeometry.validateMesh(mesh.getPolygons());
				assertTrue(Double.isFinite(mesh.getVolume()) && mesh.getVolume() > 0);
				assertTrue(Double.isFinite(mesh.getSurfaceArea()) && mesh.getSurfaceArea() > 0);
				LoftTestArtifacts.export(
						"LoftContourRefinementTest/comparisons/" + profile + "-H" + h + "-C" + options.contourSegments,
						mesh);
				System.out.println("CONTOUR " + profile + " H=" + h + " C=" + options.contourSegments + " knots="
						+ knots + " triangles=" + mesh.getPolygons().size() + " angle=" + angle + " buildTwiceMillis="
						+ millis + " publicMillis=" + publicMillis);
			}
		}
	}

	@Test
	public void originalPairedSegmentsAndScoresArePreservedExactly() throws Throwable {
		Polygon a = LoftTestArtifacts.profile("l6");
		Polygon b = LoftTestArtifacts.profile("oval20").transformed(new Transform().translate(1, 2, 6));
		LoftSmoothRuled.Mapping original = mapping(a, b);
		assertSame(original, original.refine(1));
		LoftSmoothRuled.Mapping refined = original.refine(128);
		assertEquals(original.score, refined.score, 0);
		assertEquals(original.normalVariation, refined.normalVariation, 0);
		assertTrue(refined.a.size() <= original.a.size() + 128);
		for (int i = 0; i < original.a.size(); i++) {
			int index = refined.parameters.indexOf(original.parameters.get(i));
			assertSame(original.a.get(i), refined.a.get(index));
			assertSame(original.b.get(i), refined.b.get(index));
		}
		for (int k = 0; k < refined.a.size(); k++) {
			double u = refined.parameters.get(k);
			int i = 0;
			while (i + 1 < original.a.size() && original.parameters.get(i + 1) <= u)
				i++;
			int j = (i + 1) % original.a.size();
			double t = (u - original.parameters.get(i))
					/ ((j == 0 ? 1 : original.parameters.get(j)) - original.parameters.get(i));
			assertEquals(0, refined.a.get(k)
					.minus(original.a.get(i).plus(original.a.get(j).minus(original.a.get(i)).times(t))).magnitude(),
					1e-12);
			assertEquals(0, refined.b.get(k)
					.minus(original.b.get(i).plus(original.b.get(j).minus(original.b.get(i)).times(t))).magnitude(),
					1e-12);
		}
	}

	@Test
	public void nearKnotsIncludingSeamAndTinyProfilesNeverCreateSubResolutionEdges() throws Throwable {
		for (double scale : new double[]{1, Plane.getEPSILON() * 4}) {
			Polygon a = LoftTestArtifacts.profile("square4").transformed(new Transform().scale(scale));
			Polygon b = a.transformed(new Transform().translateZ(3));
			LoftSmoothRuled.Mapping original = mapping(a, b);
			LoftSmoothRuled.Mapping refined = original.refine(129);
			assertTrue(refined.a.size() <= original.a.size() + 129);
			for (List<Vector3d> ring : java.util.Arrays.asList(refined.a, refined.b))
				for (int i = 0; i < ring.size(); i++)
					assertTrue(ring.get(i).minus(ring.get((i + 1) % ring.size())).magnitude() > Plane.getEPSILON());
			for (Vector3d p : original.a)
				assertTrue(refined.a.contains(p));
		}
	}

	@Test
	public void optionConstructorsAndInvalidResolution() {
		assertEquals(32L, (long) new Loft.SearchOptions(2, 3, 4).surfaceSegments);
		assertEquals(128L, (long) new Loft.SearchOptions(2, 3, 4).contourSegments);
		assertEquals(128L, (long) new Loft.SearchOptions(2, 3, 4, 7).contourSegments);
		assertEquals(7L, (long) new Loft.SearchOptions(2, 3, 4, 7).surfaceSegments);
		assertEquals(1L, (long) new Loft.SearchOptions(2, 3, 4, 16, 1).contourSegments);
		for (int n : new int[]{0, -1, Integer.MIN_VALUE}) {
			try {
				new Loft.SearchOptions(2, 3, 4, 16, n);
				fail("Invalid contour resolution");
			} catch (IllegalArgumentException expected) {
			}
		}
	}

	private static LoftSmoothRuled.Mapping mapping(Polygon a, Polygon b) {
		return new LoftSmoothRuled.Mapping(new LoftSmoothRuled.Boundary(a.getPoints()),
				new LoftSmoothRuled.Boundary(b.getPoints()), 0);
	}
}
