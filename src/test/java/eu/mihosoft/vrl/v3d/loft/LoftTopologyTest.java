package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;

import static org.junit.Assert.fail;

import java.util.Arrays;

import org.junit.Test;

public class LoftTopologyTest {
	private static final long[] TETRAHEDRON = {0, 2, 1, 0, 1, 3, 1, 2, 3, 2, 0, 3};

	@Test
	public void acceptsClosedOrientedEdges() {
		LoftTopology.validateClosedEdges(mesh(TETRAHEDRON.clone()));
	}

	@Test
	public void rejectsMissingFaceBeforeNativeImport() {
		reject(Arrays.copyOf(TETRAHEDRON, 9));
	}

	@Test
	public void rejectsInconsistentWinding() {
		long[] faces = TETRAHEDRON.clone();
		faces[1] = 1;
		faces[2] = 2;
		reject(faces);
	}

	@Test
	public void rejectsExtraIncidentFace() {
		long[] faces = Arrays.copyOf(TETRAHEDRON, 15);
		faces[12] = 0;
		faces[13] = 2;
		faces[14] = 1;
		reject(faces);
	}

	@Test
	public void rejectsCollapsedAndInvalidIndices() {
		reject(new long[]{0, 0, 1});
		reject(new long[]{0, 1, 4});
		reject(new long[]{-1, 0, 1});
		reject(new long[]{0, 1});
		reject(new long[0]);
	}

	private static CSG mesh(long[] faces) {
		CSG mesh = new CSG();
		mesh.setVertices(new double[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1});
		mesh.setTriangles(faces);
		return mesh;
	}

	private static void reject(long[] faces) {
		try {
			LoftTopology.validateClosedEdges(mesh(faces));
			fail("Invalid edge topology must be rejected");
		} catch (IllegalArgumentException expected) {
			// Expected edge-closure rejection;
		}
	}
}
