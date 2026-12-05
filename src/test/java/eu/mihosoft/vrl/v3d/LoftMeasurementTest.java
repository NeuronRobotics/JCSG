package eu.mihosoft.vrl.v3d;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import org.junit.Test;

import com.neuronrobotics.manifold3d.CSGManifold3d;

public class LoftMeasurementTest {
	@Test
	public void propagatesNativeMeasurementFailure() throws Throwable {
		final Exception failure = new Exception("measurement failure");
		CSGManifold3d previous = CSG.getManifold();
		CSGManifold3d backend = new CSGManifold3d() {
			@Override
			public CSG calculateAreaAndSurfaceArea(CSG mesh) throws Throwable {
				throw failure;
			}
		};
		try {
			CSG.setManifold(backend);
			try {
				Loft.polygons(square(0), square(3));
				fail("Native measurement failure must propagate");
			} catch (Exception actual) {
				assertSame(failure, actual);
			}
		} finally {
			CSG.setManifold(previous);
			backend.close();
		}
	}

	@Test
	public void rejectsInvalidNativeMeasurements() throws Throwable {
		for (final double volume : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
			CSGManifold3d previous = CSG.getManifold();
			CSGManifold3d backend = new CSGManifold3d() {
				@Override
				public CSG calculateAreaAndSurfaceArea(CSG mesh) {
					mesh.setVolume(volume);
					mesh.setSurfaceArea(1);
					return mesh;
				}
			};
			try {
				CSG.setManifold(backend);
				try {
					Loft.polygons(square(0), square(3));
					fail("Invalid native volume must be rejected");
				} catch (IllegalArgumentException expected) {
					// Expected measurement rejection;
				}
			} finally {
				CSG.setManifold(previous);
				backend.close();
			}
		}
	}

	private static Polygon square(double z) throws ColinearPointsException {
		return LoftTestArtifacts.profile("square4").transformed(new Transform().translateZ(z));
	}
}
