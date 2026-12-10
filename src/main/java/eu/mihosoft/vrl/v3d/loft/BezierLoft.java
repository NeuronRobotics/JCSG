package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.ColinearPointsException;
import eu.mihosoft.vrl.v3d.Extrude;
import eu.mihosoft.vrl.v3d.Plane;
import eu.mihosoft.vrl.v3d.Polygon;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil;
import com.neuronrobotics.manifold3d.CSGManifold3d;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Objects;

/** A straight loft sliced and rigidly placed at equal cubic-Bezier arc-length stations. */
public final class BezierLoft {
	public static final double DEFAULT_DISPLAY_THICKNESS = 0.1;
	private final double arcLength;
	private final CSG straight;
	private final List<Polygon> local, world;
	private final List<Transform> transforms;
	private final List<CSG> displays;
	private Optional<List<Transform>> contactFrames = Optional.empty();
	private Optional<BezierLoftAssembly.Result> result = Optional.empty();
	private Optional<List<Integer>> assembledCandidates = Optional.empty();

	private BezierLoft(double length, CSG straight, List<Polygon> local, List<Polygon> world,
			List<Transform> transforms, List<CSG> displays) {
		this.arcLength = length;
		this.straight = straight;
		this.local = local;
		this.world = world;
		this.transforms = transforms;
		this.displays = displays;
	}

	public static BezierLoft prepare(Polygon first, Polygon second, Vector3d start, Vector3d control1,
			Vector3d control2, Vector3d end, int sectionCount) throws Throwable {
		return prepare(first, second, start, control1, control2, end, sectionCount, DEFAULT_DISPLAY_THICKNESS);
	}

	public static BezierLoft prepare(Polygon first, Polygon second, Vector3d start, Vector3d control1,
			Vector3d control2, Vector3d end, int sectionCount, double displayThickness) throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("prepare slices=" + sectionCount)) {
			return prepareLocal(flatten(first), flatten(second), start, control1, control2, end, sectionCount,
					displayThickness);
		}
	}

	/** Preserves collection-relative XY offsets and contact-plane orientation; frame translations are ignored. */
	public static BezierLoft prepare(Polygon first, Polygon second, Vector3d start, Vector3d control1,
			Vector3d control2, Vector3d end, int sectionCount, double displayThickness, Transform firstFrame,
			Transform secondFrame) throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("prepare.contactFrames slices=" + sectionCount)) {
			if (sectionCount < 2)
				throw new IllegalArgumentException("At least two sections are required");
			CubicBezierPath path = new CubicBezierPath(start, control1, control2, end);
			List<Transform> frames = BezierFrames.sample(path, sectionCount);
			Transform initial = BezierFrames.align(frames.get(0), firstFrame);
			Transform terminal = BezierFrames.align(frames.get(sectionCount - 1), secondFrame);
			BezierLoft loft = prepareLocal(inPathFrame(first, firstFrame, initial),
					inPathFrame(second, secondFrame, terminal), start, control1, control2, end, sectionCount,
					displayThickness);
			loft.contactFrames = Optional.of(java.util.Arrays.asList(initial, terminal));
			BezierFrames.constrain(frames, initial, terminal);
			loft.transforms.clear();
			loft.transforms.addAll(frames);
			loft.world.clear();
			for (int i = 0; i < sectionCount; i++)
				loft.world.add(loft.local.get(i).transformed(frames.get(i)));
			return loft;
		}
	}

	private static Polygon inPathFrame(Polygon polygon, Transform contact, Transform pathFrame)
			throws ColinearPointsException {
		LoftGeometry.validateContour(polygon);
		Vector3d origin = new Vector3d(0, 0, 0).transformed(contact);
		List<Vector3d> points = new ArrayList<>();
		Transform inverse = pathFrame.inverse();
		for (Vector3d point : polygon.getPoints()) {
			if (Math.abs(point.z) > Plane.getEPSILON())
				throw new IllegalArgumentException("Contact profile must be in local XY");
			Vector3d placed = point.transformed(contact).minus(origin).transformed(inverse);
			if (Math.abs(placed.z) > Plane.getEPSILON())
				throw new IllegalArgumentException("Bezier endpoint tangent must be normal to its contact plane");
			points.add(new Vector3d(placed.x, placed.y, 0));
		}
		return atZero(Polygon.fromPoints(points));
	}

	private static BezierLoft prepareLocal(Polygon first, Polygon second, Vector3d start, Vector3d control1,
			Vector3d control2, Vector3d end, int sectionCount, double displayThickness) throws Throwable {
		try (LoftTiming.Scope timing = LoftTiming.section("prepare.local slices=" + sectionCount)) {
			Objects.requireNonNull(first, "first");
			Objects.requireNonNull(second, "second");
			if (sectionCount < 2)
				throw new IllegalArgumentException("At least two sections are required");
			if (!Double.isFinite(displayThickness) || displayThickness <= Plane.getEPSILON())
				throw new IllegalArgumentException("Display thickness must exceed model resolution");
			CubicBezierPath path = new CubicBezierPath(start, control1, control2, end);
			LoftSmoothRuled ruled = new LoftSmoothRuled(first,
					second.transformed(new Transform().translateZ(path.length)),
					new Loft.SearchOptions(16, 65536, 32, sectionCount - 1, 1));
			Polygon a = ruled.first, b = atZero(ruled.second);
			ArrayList<Polygon> templateFaces = new ArrayList<>();
			try (LoftTiming.Scope templateTiming = LoftTiming.section("prepare.templateFaces")) {
				templateFaces.addAll(PolygonUtil.triangulatePolygon(a.flipped()));
				templateFaces.addAll(PolygonUtil.triangulatePolygon(ruled.second.clone()));
				templateFaces.addAll(ruled.sides);
			}
			CSG straight;
			try (LoftTiming.Scope indexTiming = LoftTiming
					.section("prepare.templateIndex faces=" + templateFaces.size())) {
				straight = new CSG().processPolygonsToTriangles(templateFaces, CSG.VertexIndexing.EXACT);
			}
			LoftTopology.validateClosedEdges(straight);
			List<Polygon> local = new ArrayList<>(), world = new ArrayList<>();
			List<Transform> transforms = new ArrayList<>();
			List<CSG> displays = new ArrayList<>();
			CSGManifold3d backend = new CSGManifold3d();
			try {
				Loft.measured(backend, straight);
				Vector3d previous = path.tangent(0), x = CubicBezierPath.initialX(previous);
				for (int i = 0; i < sectionCount; i++) {
					CSG.getProgressMoniter().progressUpdate(i, sectionCount, "Bezier loft slicing", null);
					try (LoftTiming.Scope sliceTiming = LoftTiming.section("prepare.slice index=" + i)) {
						double distance = path.length * ((double) i / (sectionCount - 1));
						Polygon section;
						try (LoftTiming.Scope interpolationTiming = LoftTiming.section(
								"prepare.slice.interpolation index=" + i + " points=" + a.getVertices().size())) {
							if (i == 0)
								section = a.clone();
							else if (i == sectionCount - 1)
								section = b.clone();
							else {
								// Sample the same ruled generators at every station; retain their paired vertex order.
								List<Vector3d> points = new ArrayList<>();
								List<Vector3d> firstPoints = a.getPoints(), lastPoints = b.getPoints();
								for (int vertex = 0; vertex < firstPoints.size(); vertex++) {
									Vector3d from = firstPoints.get(vertex), to = lastPoints.get(vertex);
									points.add(from.plus(to.minus(from).times((double) i / (sectionCount - 1))));
								}
								section = Polygon.fromPoints(points);
								LoftGeometry.validateContour(section);
							}
						}
						double t = path.parameter(distance);
						Vector3d z = path.tangent(t);
						if (i > 0)
							x = CubicBezierPath.transport(x, previous, z);
						Transform frame = CubicBezierPath.frame(x, z, path.point(t));
						previous = z;
						local.add(section);
						transforms.add(frame);
						world.add(section.transformed(frame));
						Polygon lower = section.transformed(new Transform().translateZ(-displayThickness / 2));
						Polygon upper = section.transformed(new Transform().translateZ(displayThickness / 2));
						ArrayList<Polygon> previewFaces = new ArrayList<>();
						try (LoftTiming.Scope triangulationTiming = LoftTiming
								.section("prepare.slice.displayTriangulation index=" + i + " points="
										+ section.getVertices().size())) {
							previewFaces.addAll(PolygonUtil.triangulatePolygon(lower.flipped()));
							previewFaces.addAll(PolygonUtil.triangulatePolygon(upper));
							previewFaces.addAll(Extrude.monotoneExtrude(upper, lower));
						}
						CSG preview;
						try (LoftTiming.Scope indexTiming = LoftTiming
								.section("prepare.slice.index index=" + i + " faces=" + previewFaces.size())) {
							preview = new CSG().processPolygonsToTriangles(previewFaces, CSG.VertexIndexing.EXACT);
						}
						LoftTopology.validateClosedEdges(preview);
						Loft.measured(backend, preview);
						displays.add(preview);
					}
				}
			} finally {
				backend.close();
			}
			return new BezierLoft(path.length, straight, local, world, transforms, displays);
		}
	}

	private static Polygon atZero(Polygon p) throws ColinearPointsException {
		List<Vector3d> points = new ArrayList<>();
		for (Vector3d v : p.getPoints())
			points.add(new Vector3d(v.x, v.y, 0));
		Polygon flat = Polygon.fromPoints(points);
		return flat.getPlane().getNormal().z < 0 ? flat.flipped() : flat;
	}

	private static Polygon flatten(Polygon p) throws ColinearPointsException {
		LoftGeometry.validateContour(p);
		Vector3d normal = p.getPlane().getNormal().normalized();
		// Canonicalize the unoriented plane before normalizing contour winding;
		double dominant = Math.abs(normal.z) >= Math.max(Math.abs(normal.x), Math.abs(normal.y))
				? normal.z
				: Math.abs(normal.y) >= Math.abs(normal.x) ? normal.y : normal.x;
		if (dominant < 0)
			normal = normal.times(-1);
		Transform alignment = CubicBezierPath.frame(CubicBezierPath.initialX(normal), normal, new Vector3d(0, 0, 0))
				.inverse();
		Polygon flat = atZero(p.transformed(alignment));
		double minX = Double.POSITIVE_INFINITY, minY = minX, maxX = Double.NEGATIVE_INFINITY, maxY = maxX;
		for (Vector3d v : flat.getPoints()) {
			minX = Math.min(minX, v.x);
			maxX = Math.max(maxX, v.x);
			minY = Math.min(minY, v.y);
			maxY = Math.max(maxY, v.y);
		}
		return flat.transformed(new Transform().translate(-(minX + maxX) / 2, -(minY + maxY) / 2, 0));
	}

	/** Repositions prepared display slices only; no slicing, meshing, or retained-station mutation. */
	public List<CSG> previewControlPoints(Vector3d start, Vector3d control1, Vector3d control2, Vector3d end) {
		List<Transform> frames = BezierFrames.sample(new CubicBezierPath(start, control1, control2, end),
				getSectionCount());
		if (contactFrames.isPresent())
			BezierFrames.constrain(frames, contactFrames.get().get(0), contactFrames.get().get(1));
		List<CSG> preview = new ArrayList<>();
		for (int i = 0; i < displays.size(); i++)
			preview.add(displays.get(i).transformed(frames.get(i)));
		return Collections.unmodifiableList(preview);
	}

	public double getArcLength() {
		return arcLength;
	}

	public int getSectionCount() {
		return local.size();
	}

	public CSG getStraightLoft() {
		return straight.clone();
	}

	private static List<Polygon> copies(List<Polygon> source) {
		List<Polygon> copy = new ArrayList<>();
		for (Polygon p : source)
			copy.add(p.clone());
		return Collections.unmodifiableList(copy);
	}

	public List<Polygon> getLocalSections() {
		return copies(local);
	}

	public List<Polygon> getSections() {
		return copies(world);
	}

	public List<Transform> getTransforms() {
		List<Transform> copy = new ArrayList<>();
		for (Transform t : transforms)
			copy.add(t.copy());
		return Collections.unmodifiableList(copy);
	}

	public List<CSG> getDisplaySections() {
		List<CSG> copy = new ArrayList<>();
		for (CSG c : displays)
			copy.add(c.clone());
		return Collections.unmodifiableList(copy);
	}

	/** Empty until a complete endpoint-to-endpoint assembly succeeds. */
	public synchronized Optional<List<Integer>> getRetainedSectionIndices() {
		return result.map(value -> Collections.unmodifiableList(new ArrayList<>(value.indices)));
	}

	public synchronized Optional<List<Polygon>> getRetainedSections() {
		return result.map(value -> {
			List<Polygon> retained = new ArrayList<>();
			for (int index : value.indices)
				retained.add(world.get(index));
			return copies(retained);
		});
	}

	public synchronized CSG toCSG() throws Throwable {
		List<Integer> candidates = new ArrayList<>();
		for (int i = 0; i < world.size(); i++)
			candidates.add(i);
		return toCSG(candidates);
	}

	/** Assembles an ordered subset of requested stations; further pruning preserves both endpoints. */
	public synchronized CSG toCSG(List<Integer> candidateIndices) throws Throwable {
		List<Integer> candidates = new ArrayList<>(Objects.requireNonNull(candidateIndices, "candidateIndices"));
		if (!assembledCandidates.isPresent() || !assembledCandidates.get().equals(candidates)) {
			BezierLoftAssembly.Result assembled = BezierLoftAssembly.assemble(world, candidates);
			result = Optional.of(assembled);
			assembledCandidates = Optional.of(Collections.unmodifiableList(candidates));
		}
		return result.get().mesh.clone();
	}
}
