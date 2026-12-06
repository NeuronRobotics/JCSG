package eu.mihosoft.vrl.v3d.loft;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;

public class LoftValidationPolicyTest {
	private static Polygon square(double x, double z) throws Throwable {
		return Polygon.fromPoints(Arrays.asList(new Vector3d(x - 2, -2, z), new Vector3d(x + 2, -2, z),
				new Vector3d(x + 2, 2, z), new Vector3d(x - 2, 2, z)));
	}

	private static int meshValidations(Runnable action) {
		int[] count = {0};
		try (LoftTiming.Session session = LoftTiming.listen(message -> {
			if (message.startsWith("BEGIN geometry.validateMesh"))
				count[0]++;
		})) {
			action.run();
		}
		return count[0];
	}

	@Test
	public void internalValidationChecksFastSides() throws Throwable {
		Polygon a = square(0, 0), b = square(0, 10);
		int validations = meshValidations(() -> {
			try {
				Loft.polygons(a, b, Loft.Mode.FAST);
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		});
		assertEquals("FAST sides must be checked when the caller does not check them", 1, validations);
	}

	@Test
	public void deferredValidationSkipsThePerSegmentCheck() throws Throwable {
		Polygon a = square(0, 0), b = square(0, 10);
		int validations = meshValidations(() -> {
			try {
				Loft.polygons(a, b, Loft.Mode.FAST, Loft.SearchOptions.DEFAULT, Loft.Validation.DEFERRED);
			} catch (Throwable e) {
				throw new IllegalStateException(e);
			}
		});
		assertEquals("Deferring hands the same check to the assembler", 0, validations);
	}

	@Test
	public void deferredAndInternalProduceTheSameGeometry() throws Throwable {
		Polygon a = square(0, 0), b = square(0, 10);
		CSG internal = Loft.polygons(a, b, Loft.Mode.FAST);
		CSG deferred = Loft.polygons(a, b, Loft.Mode.FAST, Loft.SearchOptions.DEFAULT, Loft.Validation.DEFERRED);
		assertTrue(Arrays.equals(internal.getVertices(), deferred.getVertices()));
		assertTrue(Arrays.equals(internal.getTriangles(), deferred.getTriangles()));
		assertEquals(internal.getVolume(), deferred.getVolume(), 1e-9);
	}

	@Test
	public void deferredValidationIsRefusedForModesThatRejectByValidating() throws Throwable {
		Polygon a = square(0, 0), b = square(0, 10);
		for (Loft.Mode mode : Arrays.asList(Loft.Mode.SMOOTH_RULED, Loft.Mode.OPTIMIZED, Loft.Mode.NEAREST_BOUNDARY)) {
			try {
				Loft.polygons(a, b, mode, Loft.SearchOptions.DEFAULT, Loft.Validation.DEFERRED);
				fail("Deferred validation cannot replace the per-candidate rejection of " + mode);
			} catch (IllegalArgumentException expected) {
				assertTrue(expected.getMessage().contains("requires FAST"));
			}
		}
	}

	@Test
	public void assemblyStillRejectsSelfIntersectingEndpointsWithDeferredSegments() throws Throwable {
		List<Polygon> profiles = Arrays.asList(square(0, 0), square(0, 10).flipped());
		try {
			BezierLoftAssembly.assemble(profiles);
			fail("The merged-mesh check must still reject a self-intersecting loft");
		} catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("restore the previous control-point configuration"));
		}
	}

	@Test
	public void assemblyValidatesTheMergedMeshInsteadOfEverySegment() throws Throwable {
		List<Polygon> profiles = Arrays.asList(square(0, 0), square(0, 10), square(0, 20));
		BezierLoftAssembly.Result result = BezierLoftAssembly.assemble(profiles);
		LoftTopology.validateClosedEdges(result.mesh);
		LoftGeometry.validateMesh(result.mesh.getPolygons());
		assertEquals("4x4 profile swept 20", 320, result.mesh.getVolume(), 1e-8);
	}
}
