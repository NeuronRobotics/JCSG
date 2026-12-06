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
			// Grow both ends toward the middle; a section that touches or crosses the plane it
			// would join is skipped and the next one from that end is tried.
			List<Integer> left = new ArrayList<>();
			left.add(candidates.get(0));
			List<Integer> right = new ArrayList<>();
			right.add(candidates.get(candidates.size() - 1));
			int nextLeft = 1;
			int nextRight = candidates.size() - 2;
			boolean fromStart = true;
			while (nextLeft <= nextRight) {
				if (fromStart) {
					int candidate = candidates.get(nextLeft++);
					List<Integer> trial = new ArrayList<>(left);
					trial.add(candidate);
					if (joins(world, trial, "start", candidate))
						left = trial;
				} else {
					int candidate = candidates.get(nextRight--);
					List<Integer> trial = new ArrayList<>(right);
					trial.add(0, candidate);
					if (joins(world, trial, "end", candidate))
						right = trial;
				}
				fromStart = !fromStart;
			}
			// Join the two chains, dropping the outermost rejected section until they meet.
			int retry = 0;
			while (true) {
				List<Integer> joined = new ArrayList<>(left);
				joined.addAll(right);
				try (LoftTiming.Scope retryTiming = LoftTiming
						.section("assembly.retry index=" + retry++ + " joined=" + joined)) {
					return new Result(build(world, joined), joined);
				} catch (IllegalArgumentException failure) {
					try (LoftTiming.Scope rejected = LoftTiming.section(
							"assembly.endpointRejected joined=" + joined + " reason=" + failure.getMessage())) {
					}
					if (left.size() + right.size() == 2)
						throw new IllegalArgumentException("Bezier loft cannot connect its endpoint profiles; "
								+ "restore the previous control-point configuration. Cause: " + failure.getMessage(),
								failure);
					if (left.size() >= right.size() && left.size() > 1)
						left.remove(left.size() - 1);
					else if (right.size() > 1)
						right.remove(0);
					else
						left.remove(left.size() - 1);
				}
			}
		}
	}

	/** True when the growing chain still lofts; a touching or crossing section is skipped. */
	private static boolean joins(List<Polygon> world, List<Integer> trial, String side, int candidate)
			throws Throwable {
		try (LoftTiming.Scope scope = LoftTiming.section("assembly.candidate side=" + side + " index=" + candidate)) {
			build(world, trial);
			return true;
		} catch (IllegalArgumentException skipped) {
			try (LoftTiming.Scope rejected = LoftTiming.section("assembly.candidateRejected side=" + side + " index="
					+ candidate + " reason=" + skipped.getMessage())) {
			}
			return false;
		}
	}

	private static CSG build(List<Polygon> world, List<Integer> indices) throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("assembly.build slices=" + indices.size())) {
			ArrayList<Polygon> faces = new ArrayList<>();
			for (int i = 0; i < indices.size() - 1; i++) {
				try (LoftTiming.Scope segmentTiming = LoftTiming.section(
						"assembly.segment index=" + i + " from=" + indices.get(i) + " to=" + indices.get(i + 1))) {
					Polygon a = world.get(indices.get(i)), b = world.get(indices.get(i + 1));
					// Prepared sections share template indices; bending must not rematch their vertices.
					// The merged faces are validated once below, so per-segment side validation would repeat it.
					CSG segment = Loft.polygons(a, b, Loft.Mode.FAST, Loft.SearchOptions.DEFAULT,
							Loft.Validation.DEFERRED);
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

	private static boolean onPlane(Polygon face, Polygon plane) {
		Vector3d origin = plane.getPoints().get(0), normal = plane.getPlane().getNormal();
		for (Vector3d p : face.getPoints())
			if (Math.abs(p.minus(origin).dot(normal)) > Plane.getEPSILON())
				return false;
		return true;
	}
}
