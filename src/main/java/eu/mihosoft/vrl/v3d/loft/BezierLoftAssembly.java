package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Vector3d;
import com.neuronrobotics.manifold3d.CSGManifold3d;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Prunes interacting interior profiles while preserving both endpoint profiles. */
final class BezierLoftAssembly {
	private BezierLoftAssembly() {
	}
	static final class Result {
		final CSG mesh;
		final List<Integer> indices;

		Result(CSG mesh, List<Integer> indices) {
			this.mesh = mesh;
			this.indices = Collections.unmodifiableList(new ArrayList<>(indices));
		}
	}

	static Result assemble(List<Polygon> world) throws Throwable {
		List<Integer> all = new ArrayList<>();
		for (int i = 0; i < world.size(); i++)
			all.add(i);
		return assemble(world, all);
	}

	static Result assemble(List<Polygon> world, List<Integer> candidates) throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("assembly.assemble slices=" + candidates.size())) {
			if (candidates.size() < 2 || candidates.get(0) != 0
					|| candidates.get(candidates.size() - 1) != world.size() - 1)
				throw new IllegalArgumentException("Bezier loft candidates must retain both endpoint profiles");
			int previous = -1;
			for (int index : candidates) {
				if (index <= previous || index >= world.size())
					throw new IllegalArgumentException(
							"Bezier loft candidate indices must be strictly increasing and in range");
				previous = index;
			}
			try (LoftTiming.Scope attemptTiming = LoftTiming
					.section("assembly.fullAttempt slices=" + candidates.size())) {
				return new Result(build(world, candidates), candidates);
			} catch (IllegalArgumentException geometricFailure) {
				try (LoftTiming.Scope rejected = LoftTiming
						.section("assembly.fullRejected reason=" + geometricFailure.getMessage())) {
				}
			}
			// Keep both endpoints and skip any interior section that cannot join the accepted prefix.
			List<Integer> accepted = new ArrayList<>();
			accepted.add(candidates.get(0));
			int retry = 0;
			for (int position = 1; position < candidates.size() - 1; position++) {
				int candidate = candidates.get(position);
				accepted.add(candidate);
				try (LoftTiming.Scope candidateTiming = LoftTiming
						.section("assembly.candidate index=" + candidate + " accepted=" + accepted)) {
					build(world, accepted);
				} catch (IllegalArgumentException skipped) {
					accepted.remove(accepted.size() - 1);
					try (LoftTiming.Scope rejected = LoftTiming.section("assembly.candidateRejected index=" + candidate
							+ " accepted=" + accepted + " reason=" + skipped.getMessage())) {
					}
				}
			}
			int endpoint = candidates.get(candidates.size() - 1);
			while (true) {
				accepted.add(endpoint);
				try (LoftTiming.Scope retryTiming = LoftTiming.section(
						"assembly.retry index=" + retry++ + " to=" + endpoint + " slices=" + accepted.size())) {
					return new Result(build(world, accepted), accepted);
				} catch (IllegalArgumentException failure) {
					accepted.remove(accepted.size() - 1);
					try (LoftTiming.Scope rejected = LoftTiming.section("assembly.endpointRejected to=" + endpoint
							+ " accepted=" + accepted + " reason=" + failure.getMessage())) {
					}
					if (accepted.size() == 1)
						throw new IllegalArgumentException("Bezier loft cannot connect its endpoint profiles; "
								+ "restore the previous control-point configuration. Cause: " + failure.getMessage(),
								failure);
					accepted.remove(accepted.size() - 1);
				}
			}
		}
	}

	private static CSG build(List<Polygon> world, List<Integer> indices) throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("assembly.build slices=" + indices.size())) {
			requireHalfspace(world.get(indices.get(1)), world.get(0), 1);
			if (indices.get(indices.size() - 1) == world.size() - 1)
				requireHalfspace(world.get(indices.get(indices.size() - 2)), world.get(world.size() - 1), -1);
			ArrayList<Polygon> faces = new ArrayList<>();
			for (int i = 0; i < indices.size() - 1; i++) {
				try (LoftTiming.Scope segmentTiming = LoftTiming.section(
						"assembly.segment index=" + i + " from=" + indices.get(i) + " to=" + indices.get(i + 1))) {
					Polygon a = world.get(indices.get(i)), b = world.get(indices.get(i + 1));
					// Prepared sections share template indices; bending must not rematch their vertices.
					CSG segment = Loft.polygons(a, b, Loft.Mode.FAST);
					try (LoftTiming.Scope capTiming = LoftTiming.section("assembly.stripCaps index=" + i)) {
						for (Polygon face : segment.generatePolygonsFromMesh()) {
							if (i > 0 && onPlane(face, a) || i < indices.size() - 2 && onPlane(face, b))
								continue;
							faces.add(face);
						}
					}
				}
			}
			CSG mesh;
			try (LoftTiming.Scope indexTiming = LoftTiming.section("assembly.index faces=" + faces.size())) {
				mesh = new CSG().processPolygonsToTriangles(faces, CSG.VertexIndexing.EXACT);
			}
			LoftTopology.validateClosedEdges(mesh);
			try (LoftTiming.Scope intersectionTiming = LoftTiming
					.section("assembly.globalIntersection faces=" + faces.size())) {
				LoftGeometry.validateMesh(faces);
			}
			CSGManifold3d backend = new CSGManifold3d();
			try {
				Loft.measured(backend, mesh);
			} finally {
				backend.close();
			}
			return mesh;
		}
	}

	private static void requireHalfspace(Polygon profile, Polygon endpoint, int direction) {
		Vector3d origin = endpoint.getPoints().get(0), normal = endpoint.getPlane().getNormal();
		for (Vector3d point : profile.getPoints())
			if (!(direction * point.minus(origin).dot(normal) > Plane.getEPSILON()))
				throw new IllegalArgumentException("Bezier loft section reverses an endpoint tangent");
	}

	private static boolean onPlane(Polygon face, Polygon plane) {
		Vector3d origin = plane.getPoints().get(0), normal = plane.getPlane().getNormal();
		for (Vector3d p : face.getPoints())
			if (Math.abs(p.minus(origin).dot(normal)) > Plane.getEPSILON())
				return false;
		return true;
	}
}
