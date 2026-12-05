package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;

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

	@Test
	public void measurementDoesNotReplaceValidatedCorrespondence() throws Throwable {
		CSGManifold3d previous = CSG.getManifold();
		final CSG[] measured = new CSG[1];
		CSGManifold3d backend = new CSGManifold3d() {
			@Override
			public CSG calculateAreaAndSurfaceArea(CSG mesh) {
				measured[0] = mesh;
				CSG result = new CSG();
				result.setVolume(48);
				result.setSurfaceArea(80);
				return result;
			}
		};
		try {
			CSG.setManifold(backend);
			CSG result = Loft.polygons(square(0), square(3));
			assertSame(measured[0], result);
			org.junit.Assert.assertEquals(48, result.getVolume(), 0);
			org.junit.Assert.assertEquals(80, result.getSurfaceArea(), 0);
			LoftTopology.validateClosedEdges(result);
		} finally {
			CSG.setManifold(previous);
			backend.close();
		}
	}

	private static Polygon square(double z) throws ColinearPointsException {
		return LoftTestArtifacts.profile("square4").transformed(new Transform().translateZ(z));
	}
}
