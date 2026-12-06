package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Transform;
import eu.mihosoft.vrl.v3d.Vector3d;
import java.util.ArrayList;
import java.util.List;
import javax.vecmath.Matrix4d;
import javax.vecmath.Quat4d;

/** Rotation-minimizing stations with interpolated endpoint rotation corrections. */
final class BezierFrames {
	static List<Transform> sample(CubicBezierPath path, int count) {
		try (LoftTiming.Scope timing = LoftTiming.section("frames.sample slices=" + count)) {
			List<Transform> frames = new ArrayList<>();
			Vector3d previous = path.tangent(0), x = CubicBezierPath.initialX(previous);
			for (int i = 0; i < count; i++) {
				double t = path.parameter(path.length * i / (count - 1));
				Vector3d z = path.tangent(t);
				if (i > 0)
					x = CubicBezierPath.transport(x, previous, z);
				frames.add(CubicBezierPath.frame(x, z, path.point(t)));
				previous = z;
			}
			return frames;
		}
	}

	static Transform align(Transform frame, Transform contact) {
		Matrix4d m = frame.getInternalMatrix(), c = contact.getInternalMatrix();
		Vector3d z = new Vector3d(m.m02, m.m12, m.m22);
		Vector3d normal = new Vector3d(c.m02, c.m12, c.m22).normalized();
		// Section planes are unoriented; choose the normal closest to the path tangent;
		if (z.dot(normal) < 0)
			normal = normal.times(-1);
		Vector3d x = CubicBezierPath.transport(new Vector3d(m.m00, m.m10, m.m20), z, normal);
		return CubicBezierPath.frame(x, normal, new Vector3d(0, 0, 0));
	}

	static void constrain(List<Transform> frames, Transform first, Transform last) {
		try (LoftTiming.Scope timing = LoftTiming.section("frames.constrain slices=" + frames.size())) {
			Quat4d a = correction(frames.get(0), first);
			Quat4d b = correction(frames.get(frames.size() - 1), last);
			for (int i = 0; i < frames.size(); i++) {
				Matrix4d source = frames.get(i).getInternalMatrix();
				double x = source.m03, y = source.m13, z = source.m23;
				Quat4d q = new Quat4d();
				q.interpolate(a, b, (double) i / (frames.size() - 1));
				Matrix4d rotation = new Matrix4d();
				rotation.set(q);
				rotation.mul(source);
				rotation.m03 = x;
				rotation.m13 = y;
				rotation.m23 = z;
				frames.set(i, new Transform(rotation));
			}
		}
	}

	private static Quat4d correction(Transform source, Transform target) {
		Matrix4d inverse = new Matrix4d(source.getInternalMatrix());
		inverse.m03 = inverse.m13 = inverse.m23 = 0;
		inverse.invert();
		Matrix4d matrix = new Matrix4d(target.getInternalMatrix());
		matrix.m03 = matrix.m13 = matrix.m23 = 0;
		matrix.mul(inverse);
		Quat4d result = new Quat4d();
		result.set(matrix);
		result.normalize();
		return result;
	}
}
