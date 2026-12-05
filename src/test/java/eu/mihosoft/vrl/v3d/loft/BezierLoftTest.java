package eu.mihosoft.vrl.v3d.loft;
import eu.mihosoft.vrl.v3d.*;
import com.neuronrobotics.manifold3d.CSGManifold3d;
import org.junit.Test;
import static org.junit.Assert.*;
public class BezierLoftTest {
	@Test
	public void lShapeToOvalAlongSpatialBezier() throws Throwable {
		String label = "BezierLoftTest/lShapeToOvalAlongSpatialBezier";
		LoftTestArtifacts.beginCase(label);
		Polygon first = LoftTestArtifacts.profile("l6");
		Polygon second = LoftTestArtifacts.profile("oval20");
		Vector3d start = v(0, 0, 0), control1 = v(0, 0, 30);
		Vector3d control2 = v(30, 10, 60), end = v(40, 20, 90);
		int sectionCount = 12;
		BezierLoft loft = BezierLoft.prepare(first, second, start, control1, control2, end, sectionCount);
		assertEquals(sectionCount, loft.getSectionCount());
		assertTrue(loft.getArcLength() > end.minus(start).magnitude());
		java.util.List<Transform> frames = loft.getTransforms();
		java.util.List<Polygon> sections = loft.getSections();
		java.util.List<CSG> previews = loft.getDisplaySections();
		assertEquals(sectionCount, sections.size());
		assertEquals(sectionCount, previews.size());
		assertEquals(0, v(0, 0, 0).transformed(frames.get(0)).minus(start).magnitude(), 1e-10);
		assertEquals(0, v(0, 0, 0).transformed(frames.get(sectionCount - 1)).minus(end).magnitude(), 1e-10);
		CSG solid = loft.toCSG();
		assertTrue(Double.isFinite(solid.getVolume()) && solid.getVolume() > 0);
		assertTrue(Double.isFinite(solid.getSurfaceArea()) && solid.getSurfaceArea() > 0);
		LoftTopology.validateClosedEdges(solid);
		LoftGeometry.validateMesh(solid.getPolygons());
		LoftTestArtifacts.export(label + "/straight-template", loft.getStraightLoft());
		LoftTestArtifacts.export(label + "/curved-loft", solid);
		for (int i = 0; i < sectionCount; i++) {
			CSG preview = previews.get(i);
			assertEquals(BezierLoft.DEFAULT_DISPLAY_THICKNESS, preview.getTotalZ(), 1e-10);
			LoftTopology.validateClosedEdges(preview);
			LoftTestArtifacts.export(label + String.format(java.util.Locale.ROOT, "/section-%02d", i),
					preview.transformed(frames.get(i)));
		}
	}

	private static Vector3d v(double x, double y, double z) {
		return new Vector3d(x, y, z);
	}

	private static Polygon square() throws Throwable {
		return LoftTestArtifacts.profile("square4");
	}

	@Test
	public void straightPrismAndLocalDisplays() throws Throwable {
		String label = "BezierLoftTest/straightPrismAndLocalDisplays";
		LoftTestArtifacts.beginCase(label);
		BezierLoft loft = BezierLoft.prepare(square(), square(), v(0, 0, 0), v(0, 0, 10), v(0, 0, 20), v(0, 0, 30), 5);
		assertEquals(30, loft.getArcLength(), 1e-9);
		assertEquals(5, loft.getSectionCount());
		CSG solid = loft.toCSG();
		assertEquals(480, solid.getVolume(), 1e-6);
		assertEquals(512, solid.getSurfaceArea(), 1e-6);
		LoftTopology.validateClosedEdges(solid);
		LoftTestArtifacts.export(label + "/template", loft.getStraightLoft());
		LoftTestArtifacts.export(label + "/final", solid);
		for (int i = 0; i < 5; i++) {
			CSG preview = loft.getDisplaySections().get(i);
			assertEquals(1.6, preview.getVolume(), 1e-7);
			assertEquals(.1, preview.getTotalZ(), 1e-8);
			assertEquals(-.05, preview.getMinZ(), 1e-8);
			LoftTestArtifacts.export(label + "/section" + i, preview.transformed(loft.getTransforms().get(i)));
		}
		loft.getLocalSections().get(0).getPoints().get(0).x = 999;
		assertTrue(loft.getLocalSections().get(0).getPoints().get(0).x < 10);
	}

	@Test
	public void curvedLengthFramesAndAssembly() throws Throwable {
		String label = "BezierLoftTest/curvedLengthFramesAndAssembly";
		LoftTestArtifacts.beginCase(label);
		Vector3d p = v(0, 0, 0), q = v(0, 0, 30), r = v(10, 5, 60), s = v(20, 10, 90);
		CubicBezierPath path = new CubicBezierPath(p, q, r, s);
		double reference = 0;
		Vector3d prev = p;
		for (int i = 1; i <= 100000; i++) {
			Vector3d next = path.point(i / 100000.0);
			reference += next.minus(prev).magnitude();
			prev = next;
		}
		assertEquals(reference, path.length, 1e-7);
		BezierLoft loft = BezierLoft.prepare(square(), square(), p, q, r, s, 9);
		for (int i = 0; i < 9; i++) {
			Transform frame = loft.getTransforms().get(i);
			Vector3d origin = v(0, 0, 0).transformed(frame);
			Vector3d x = v(1, 0, 0).transformed(frame).minus(origin), y = v(0, 1, 0).transformed(frame).minus(origin),
					z = v(0, 0, 1).transformed(frame).minus(origin);
			assertEquals(1, x.magnitude(), 1e-12);
			assertEquals(1, y.magnitude(), 1e-12);
			assertEquals(1, z.magnitude(), 1e-12);
			assertEquals(0, x.dot(y), 1e-12);
			assertEquals(0, x.dot(z), 1e-12);
			assertEquals(0, z.minus(path.tangent(path.parameter(path.length * i / 8))).magnitude(), 1e-12);
		}
		for (int station = 0; station < 8; station++) {
			double from = path.parameter(path.length * station / 8),
					to = path.parameter(path.length * (station + 1) / 8);
			double arc = 0;
			Vector3d previous = path.point(from);
			for (int sample = 1; sample <= 10000; sample++) {
				Vector3d point = path.point(from + (to - from) * sample / 10000.0);
				arc += point.minus(previous).magnitude();
				previous = point;
			}
			assertEquals(path.length / 8, arc, 1e-7);
		}
		CSG solid = loft.toCSG();
		LoftTopology.validateClosedEdges(solid);
		assertTrue(solid.getVolume() > 0);
		LoftTestArtifacts.export(label + "/template", loft.getStraightLoft());
		LoftTestArtifacts.export(label + "/final", solid);
	}

	@Test
	public void limitingTangentsAndReversedVertical() throws Throwable {
		BezierLoft loft = BezierLoft.prepare(square(), square(), v(0, 0, 10), v(0, 0, 10), v(0, 0, 0), v(0, 0, 0), 2);
		assertEquals(10, loft.getArcLength(), 1e-9);
		assertEquals(160, loft.toCSG().getVolume(), 1e-6);
	}

	@Test
	public void rejectsStationaryPaths() {
		try {
			new CubicBezierPath(v(0, 0, 0), v(0, 0, 1), v(0, 0, -1), v(0, 0, 0));
			fail();
		} catch (IllegalArgumentException expected) {
		}
		try {
			new CubicBezierPath(v(0, 0, 0), v(0, 0, 0), v(0, 0, 0), v(0, 0, 0));
			fail();
		} catch (IllegalArgumentException expected) {
		}
	}

	@Test
	public void strictSliceDoesNotFallback() throws Throwable {
		CSGManifold3d backend = new CSGManifold3d() {
			@Override
			public java.util.ArrayList<Polygon> slice(CSG solid, double height) throws Throwable {
				throw new IllegalStateException("expected");
			}
		};
		try {
			Slice.atHeight(new CSG(), 1, backend);
			fail();
		} catch (IllegalStateException expected) {
			assertEquals("expected", expected.getMessage());
		} finally {
			backend.close();
		}
	}

	@Test
	public void dissimilarConcaveProfiles() throws Throwable {
		String label = "BezierLoftTest/dissimilarConcaveProfiles";
		LoftTestArtifacts.beginCase(label);
		String[][] pairs = {{"u-bottom", "u-top"}, {"l6", "oval12"}};
		for (int j = 0; j < pairs.length; j++) {
			BezierLoft loft = BezierLoft.prepare(LoftTestArtifacts.profile(pairs[j][0]),
					LoftTestArtifacts.profile(pairs[j][1]), v(0, 0, 0), v(0, 0, 40), v(5, 0, 80), v(10, 0, 120), 7);
			CSG solid = loft.toCSG();
			LoftTopology.validateClosedEdges(solid);
			assertTrue(solid.getVolume() > 0);
			LoftTestArtifacts.export(label + "/template" + j, loft.getStraightLoft());
			LoftTestArtifacts.export(label + "/final" + j, solid);
		}
	}

	@Test
	public void tightBendFailsRatherThanRepairing() throws Throwable {
		try {
			BezierLoft.prepare(square(), square(), v(0, 0, 0), v(0, 0, 1), v(1, 0, 1), v(1, 0, 0), 5).toCSG();
			fail();
		} catch (IllegalArgumentException expected) {
		}
	}

	@Test
	public void obliqueProfileFlatteningAndAxisFrames() throws Throwable {
		Polygon rotated = square().transformed(new Transform().rotX(37).rotY(29).translate(10, -20, 30));
		BezierLoft loft = BezierLoft.prepare(rotated, rotated, v(2, 3, 4), v(12, 3, 4), v(22, 3, 4), v(32, 3, 4), 4);
		assertEquals(480, loft.toCSG().getVolume(), 1e-6);
		for (Polygon section : loft.getLocalSections())
			for (Vector3d point : section.getPoints())
				assertEquals(0, point.z, 0);
		Vector3d origin = v(0, 0, 0).transformed(loft.getTransforms().get(0));
		assertEquals(0, origin.minus(v(2, 3, 4)).magnitude(), 1e-12);
		assertEquals(0, v(0, 0, 1).transformed(loft.getTransforms().get(0)).minus(origin).minus(v(1, 0, 0)).magnitude(),
				1e-12);
	}

	@Test
	public void nearDownFrameIsRigidAndWindingDoesNotMirror() throws Throwable {
		Vector3d z = v(1e-7, 0, -1).normalized(), x = CubicBezierPath.initialX(z);
		assertEquals(0, x.dot(z), 1e-15);
		assertEquals(1, x.magnitude(), 1e-15);
		Polygon l = LoftTestArtifacts.profile("l6");
		BezierLoft forward = BezierLoft.prepare(l, l, v(0, 0, 0), v(0, 0, 10), v(0, 0, 20), v(0, 0, 30), 2);
		BezierLoft reversed = BezierLoft.prepare(l.flipped(), l.flipped(), v(0, 0, 0), v(0, 0, 10), v(0, 0, 20),
				v(0, 0, 30), 2);
		for (Vector3d point : forward.getLocalSections().get(0).getPoints()) {
			double nearest = Double.POSITIVE_INFINITY;
			for (Vector3d other : reversed.getLocalSections().get(0).getPoints())
				nearest = Math.min(nearest, point.minus(other).magnitude());
			assertEquals(0, nearest, 1e-12);
		}
		assertEquals(forward.toCSG().getVolume(), reversed.toCSG().getVolume(), 1e-8);
	}
}
