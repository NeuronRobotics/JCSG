package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

import static org.junit.Assert.fail;

import java.util.Arrays;

import org.junit.Test;

public class LoftIntersectionTest {
	@Test
	public void acceptsNarrowFansMeetingOnlyAtTheirApex() throws Exception {
		LoftGeometry.validateMesh(Arrays.asList(
				triangle(2.45692878089645, 2.6850836677727004, 6, 2.4653085433448254, 2.680600997795453, 6, 1,
						2.600616479383869, 0),
				triangle(2.4400050159227633, 2.693971460889654, 6, 2.4484941659029342, 2.689540544737067, 6, 1,
						2.600616479383869, 0)));
	}

	@Test
	public void acceptsAdjacentCoplanarFaces() throws Exception {
		LoftGeometry
				.validateMesh(Arrays.asList(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(2, 0, 0, 2, 2, 0, 0, 2, 0)));
	}

	@Test
	public void acceptsFoldedFacesMeetingOnlyAtTheirEdge() throws Exception {
		LoftGeometry
				.validateMesh(Arrays.asList(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(2, 0, 0, 0, 0, 0, 0, 0, 2)));
	}

	@Test
	public void acceptsFacesMeetingOnlyAtTheirVertex() throws Exception {
		LoftGeometry.validateMesh(
				Arrays.asList(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(0, 0, 0, -2, 0, 1, 0, -2, 1)));
	}

	@Test
	public void rejectsCoplanarOverlapDespiteSharedEdge() throws Exception {
		reject(triangle(0, 0, 0, 2, 0, 0, 0, 2, 0), triangle(2, 0, 0, 0, 0, 0, 0.5, 0.5, 0));
	}

	@Test
	public void rejectsPiercingWithoutSharedVertices() throws Exception {
		reject(triangle(0, 0, 0, 4, 0, 0, 0, 4, 0), triangle(1, 1, -1, 1, 1, 1, 2, 1, 1));
	}

	@Test
	public void rejectsCrossingBeyondSharedVertex() throws Exception {
		reject(triangle(0, 0, 0, 4, 0, 0, 0, 4, 0), triangle(0, 0, 0, 2, 1, -1, 2, 1, 1));
	}

	@Test
	public void rejectsContainedCoplanarFace() throws Exception {
		reject(triangle(0, 0, 0, 4, 0, 0, 0, 4, 0), triangle(1, 1, 0, 2, 1, 0, 1, 2, 0));
	}

	@Test
	public void rejectsNonAdjacentContact() throws Exception {
		reject(triangle(0, 0, 0, 4, 0, 0, 0, 4, 0), triangle(1, 1, 0, 1, 1, 1, 2, 1, 1));
	}

	private static void reject(Polygon first, Polygon second) throws ColinearPointsException {
		for (Transform transform : Arrays.asList(new Transform(), new Transform().rotX(90),
				new Transform().rotY(37).rotZ(23).translateX(100))) {
			try {
				LoftGeometry.validateMesh(Arrays.asList(first.transformed(transform), second.transformed(transform)));
				fail("Intersecting faces must be rejected");
			} catch (IllegalArgumentException expected) {
				// Expected geometric rejection;
			}
		}
	}

	private static Polygon triangle(double... xyz) throws ColinearPointsException {
		return Polygon.fromPoints(Arrays.asList(new Vector3d(xyz[0], xyz[1], xyz[2]),
				new Vector3d(xyz[3], xyz[4], xyz[5]), new Vector3d(xyz[6], xyz[7], xyz[8])));
	}
}
