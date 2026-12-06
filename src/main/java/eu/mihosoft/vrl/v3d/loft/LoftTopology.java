package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;

import java.util.HashMap;
import java.util.Map;

/** Checks oriented edge closure before native mesh import. */
final class LoftTopology {
	private LoftTopology() {
	}

	static void validateClosedEdges(CSG mesh) {
		try (LoftTiming.Scope timing = LoftTiming.section("topology.validateClosedEdges")) {
			long[] triangles = mesh.getTriangles();
			long vertexCount = mesh.getVertCount();
			if (triangles == null || triangles.length == 0 || triangles.length % 3 != 0)
				throw new IllegalArgumentException("Loft requires a nonempty triangle mesh");
			Map<Long, EdgeUse> edges = new HashMap<>();
			for (int i = 0; i < triangles.length; i += 3) {
				for (int j = 0; j < 3; j++) {
					long a = triangles[i + j], b = triangles[i + (j + 1) % 3];
					if (a < 0 || b < 0 || a >= vertexCount || b >= vertexCount || a == b)
						throw new IllegalArgumentException("Loft has an invalid triangle edge");
					// Vertex indices fit in 32 bits because vertex storage is a Java array;
					long key = (Math.min(a, b) << 32) | Math.max(a, b);
					EdgeUse use = edges.get(key);
					if (use == null) {
						use = new EdgeUse();
						edges.put(key, use);
					}
					use.count++;
					use.direction += a < b ? 1 : -1;
					if (use.count > 2)
						throw new IllegalArgumentException("Loft has an edge shared by more than two faces");
				}
			}
			for (EdgeUse use : edges.values()) {
				if (use.count != 2 || use.direction != 0)
					throw new IllegalArgumentException("Loft has an open or inconsistently oriented edge");
			}
		}
	}

	private static final class EdgeUse {
		int count;
		int direction;
	}
}
