package eu.mihosoft.vrl.v3d.loft;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import eu.mihosoft.vrl.v3d.CSG;
import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;

/** Frozen display slices; restoring a preview never rebuilds the loft. */
public final class BezierLoftPreviewSnapshot implements Serializable {
	private static final long serialVersionUID = 1L;
	private final List<CSG> displays;
	private final Transform first, last;

	public BezierLoftPreviewSnapshot(BezierLoft loft) {
		displays = new ArrayList<>(loft.getDisplaySections());
		List<Transform> frames = loft.getTransforms();
		first = frames.get(0).copy();
		last = frames.get(frames.size() - 1).copy();
	}

	public List<CSG> preview(Vector3d start, Vector3d control1, Vector3d control2, Vector3d end) {
		List<Transform> frames = BezierFrames.sample(new CubicBezierPath(start, control1, control2, end),
				displays.size());
		BezierFrames.constrain(frames, first, last);
		List<CSG> result = new ArrayList<>();
		for (int i = 0; i < displays.size(); i++)
			result.add(displays.get(i).transformed(frames.get(i)));
		return Collections.unmodifiableList(result);
	}
}
