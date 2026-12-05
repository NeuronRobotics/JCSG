/**
 * Plane.java
 *
 * Copyright 2014-2014 Michael Hoffer info@michaelhoffer.de. All rights
 * reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice,
 * this list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 * this list of conditions and the following disclaimer in the documentation
 * and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY Michael Hoffer info@michaelhoffer.de "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL Michael Hoffer info@michaelhoffer.de OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS;
 * OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY,
 * WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR
 * OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
 * ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 * The views and conclusions contained in the software and documentation are
 * those of the authors and should not be interpreted as representing official
 * policies, either expressed or implied, of Michael Hoffer
 * info@michaelhoffer.de.
 */
package eu.mihosoft.vrl.v3d;

import java.io.Serializable;
// # class Plane
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a plane in 3D space.
 *
 * @author Michael Hoffer &lt;info@michaelhoffer.de&gt;
 */
public class Plane implements Serializable {
	private static final long serialVersionUID = 1138941934083106028L;
	private static IPolygonDebugger debugger = null;
	private static boolean useDebugger = false;
	/**
	 * EPSILON is the tolerance used by
	 * {@link #splitPolygon(eu.mihosoft.vrl.v3d.Polygon, java.util.List, java.util.List, java.util.List, java.util.List) }
	 * to decide if a point is on the plane. public static final double EPSILON
	 */

	private static double EPSILON = 1.0e-8;
	public static double EPSILON_Point = getEPSILON();
	// public static double EPSILON_duplicate = 1.0e-4;
	/**
	 * XY plane.
	 */
	public static final Plane XY_PLANE = new Plane(Vector3d.Z_ONE, 1);
	/**
	 * XZ plane.
	 */
	public static final Plane XZ_PLANE = new Plane(Vector3d.Y_ONE, 1);
	/**
	 * YZ plane.
	 */
	public static final Plane YZ_PLANE = new Plane(Vector3d.X_ONE, 1);

	/**
	 * Normal vector.
	 */
	private Vector3d normal;
	/**
	 * Distance to origin.
	 */
	private double dist;
	private double lengthSquared;

	/**
	 * Constructor. Creates a new plane defined by its normal vector and the
	 * distance to the origin.
	 *
	 * @param normal
	 *            plane normal
	 * @param dist
	 *            distance from origin
	 */
	public Plane(Vector3d normal, double dist) {
		this.setNormal(normal.normalized());
		this.setDist(dist);
	}

	/**
	 * Constructor. Creates a new plane defined by its normal vector and the
	 * distance to the origin.
	 *
	 * @param normal
	 *            plane normal
	 * @param dist
	 *            distance from origin
	 * @throws ColinearPointsException
	 */
	public Plane(List<Vertex> vertices, Vector3d testNorm) throws ColinearPointsException {
		Vector3d a = vertices.get(0).pos;
		Vector3d n = computeNormal(vertices, testNorm);
		this.setNormal(n);
		this.setDist(n.dot(a));
	}

	/**
	 * Constructor. Creates a new plane defined by its normal vector and the
	 * distance to the origin.
	 *
	 * @param normal
	 *            plane normal
	 * @param dist
	 *            distance from origin
	 */
	public Plane(Vector3d normal, List<Vertex> vertices) {
		this.setNormal(normal.normalized());
		this.setDist(normal.dot(vertices.get(0).pos));
	}

	/**
	 * Constructor. Creates a new plane defined by its normal vector and the
	 * distance to the origin.
	 *
	 * @param normal
	 *            plane normal
	 * @param dist
	 *            distance from origin
	 */
	public Plane(Vector3d normal, Vector3d vertice) {
		this.setNormal(normal.normalized());
		this.setDist(normal.dot(vertice));
	}

	/**
	 * Creates a plane defined by the the specified points.
	 *
	 * @param vector3d
	 *
	 * @param a
	 *            first point
	 * @param b
	 *            second point
	 * @param c
	 *            third point
	 * @return a plane
	 */
	public static Plane createFromPoints(List<Vertex> vertices) throws ColinearPointsException {
		return createFromPoints(vertices, null);
	}

	/**
	 * Creates a plane defined by the the specified points.
	 *
	 * @param vector3d
	 *
	 * @param a
	 *            first point
	 * @param b
	 *            second point
	 * @param c
	 *            third point
	 * @return a plane
	 */
	public static Plane createFromPoints(List<Vertex> vertices, Vector3d testNorm) throws ColinearPointsException {
		return new Plane(vertices, testNorm);
	}

	public Vector3d computeNormal(List<Vertex> vertices) throws ColinearPointsException {
		return computeNormal(vertices, null);
	}

	public Vector3d computeNormal(List<Vertex> vertices, Vector3d testNorm) throws ColinearPointsException {

		if (vertices == null || vertices.size() < 3) {
			ColinearPointsException colinearPointsException = new ColinearPointsException(
					"Can not find normal without at least 3 points " + vertices);
			colinearPointsException.printStackTrace();
			throw colinearPointsException;
		}
		// Translation-relative area vectors avoid cancellation in absolute-coordinate products;
		Vector3d normal = new Vector3d(0, 0, 0);
		Vector3d origin = vertices.get(0).pos;
		int n = vertices.size();
		for (int i = 1; i < n - 1; i++) {
			Vector3d current = vertices.get(i).pos;
			Vector3d next = vertices.get(i + 1).pos;
			double cx = current.x - origin.x, cy = current.y - origin.y, cz = current.z - origin.z;
			double nx = next.x - origin.x, ny = next.y - origin.y, nz = next.z - origin.z;
			normal.x += cy * nz - cz * ny;
			normal.y += cz * nx - cx * nz;
			normal.z += cx * ny - cy * nx;
		}
		if (isValidNormal(normal)) {
			return normal.normalized();
		}
		throw new ColinearPointsException("Failed to compute the normal! " + vertices);
	}

	private boolean isValidNormal(Vector3d normal) {
		if (Double.isFinite(normal.x) && Double.isFinite(normal.y) && Double.isFinite(normal.z)) {
			setLengthSquared(normal.x * normal.x + normal.y * normal.y + normal.z * normal.z);
			return getLengthSquared() > 0; // Compare squared values
		}
		return false;
	}

	public boolean checkNormal(ArrayList<Vertex> vertex) {
		Plane p = null;
		try {
			p = Plane.createFromPoints(vertex, getNormal());
		} catch (Exception ex) {
			// ex.printStackTrace();
		}
		if (p != null) {
			Vector3d normal = p.getNormal();
			Vector3d normal2 = getNormal();
			double dot = 1 - Math.abs(normal.dot(normal2));
			// check for actual misallignment
			double d = Plane.getEPSILON();
			if (dot < d)
				return true;
			double e3 = (normal.x) - (normal2.x);
			double e4 = (normal.y) - (normal2.y);
			double e5 = (normal.z) - (normal2.z);
			if (e3 > d || e4 > d || e5 > d) {
				double e = Math.abs(normal.x) - Math.abs(normal2.x);
				double e2 = Math.abs(normal.y) - Math.abs(normal2.y);
				double f = Math.abs(normal.z) - Math.abs(normal2.z);
				if (e > d || e2 > d || f > d) {
					return false;
				}
				return false;
			}
		}
		return true;
	}

	public static Vector3d computeNormalCrossProduct(List<Vertex> verts) {
		int n = verts.size();
		if (n < 3)
			return new Vector3d(0, 0, 1);

		// 1. Build all edge vectors
		List<Vector3d> edges = new ArrayList<>();

		for (int j = 0; j < n; j++) {
			Vector3d e = verts.get((j + 1) % n).pos.minus(verts.get(j).pos);
			edges.add(e);

		}

		// 2. Find pair with smallest |dot| / (|e1||e2|)
		double bestScore = Double.POSITIVE_INFINITY;
		Vector3d bestE1 = null, bestE2 = null;
		for (int i = 0; i < edges.size(); i++) {
			Vector3d e1 = edges.get(i);
			double len1 = e1.length();
			for (int j = i + 1; j < edges.size(); j++) {
				Vector3d e2 = edges.get(j);
				double len2 = e2.length();
				double score = Math.abs(e1.dot(e2)) / (len1 * len2);
				if (score < bestScore) {
					bestScore = score;
					bestE1 = e1;
					bestE2 = e2;
				}
			}
		}

		// 3. Fallback: use first three vertices if no good pair found
		if (bestE1 == null) {
			Vector3d v0 = verts.get(0).pos;
			bestE1 = verts.get(1).pos.minus(v0);
			bestE2 = verts.get(2).pos.minus(v0);
		}

		// 4. Compute normal
		Vector3d normal = bestE1.cross(bestE2);
		if (normal.magnitude() < Plane.getEPSILON()) {
			throw new RuntimeException("Fail! Normal can not be computed");
		}
		normal.normalize();
		Vector3d v0 = verts.get(0).pos;
		Vector3d std = verts.get(1).pos.minus(v0).cross(verts.get(2).pos.minus(v0)).normalized();
		if (normal.dot(std) < 0) {
			normal = normal.negated();
		}
		return normal;
	}

	// public static Vector3d computeNormal(List<Vertex> vertices) {
	// if (vertices == null || vertices.size() < 3) {
	// return new Vector3d(0, 0, 1); // Default normal for degenerate cases
	// }
	//
	// // First attempt: Newell's method
	// Vector3d normal = new Vector3d(0, 0, 0);
	// int n = vertices.size();
	// Vector3d lastValid = null;
	// Vector3d corner = vertices.get(0).pos;
	// for (int i = 0; i < n; i++) {
	// Vector3d current = corner.minus(
	// vertices.get(i).pos).times(PolygonUtil.triangleScale);
	// Vector3d next = corner.minus( vertices.get((i + 1) %
	// n).pos).times(PolygonUtil.triangleScale);
	//
	// // Correct Newell's Method formulas
	// normal.x += (current.y - next.y) * (current.z + next.z); // (y1-y2)(z1+z2)
	// normal.y += (current.z - next.z) * (current.x + next.x); // (z1-z2)(x1+x2)
	// normal.z += (current.x - next.x) * (current.y + next.y);
	// if (i >= 2) {
	// if(Math.abs(normal.magnitude())>0) {
	// Vector3d normalized = normal.normalized();
	// if (isValidNormal(normalized, 1-Plane.getEPSILON())) {
	// lastValid = normalized;
	// }
	// }
	// }
	// }
	// if(lastValid!=null)
	// if (isValidNormal(lastValid, 1-Plane.getEPSILON())) {
	// return lastValid.normalized();
	// }
	// throw new RuntimeException("Mesh has problems, can not work around it
	// "+lastValid);
	// }

	private static Vector3d multiplyMatrixVector(double[][] matrix, Vector3d vector) {
		return new Vector3d(matrix[0][0] * vector.x + matrix[0][1] * vector.y + matrix[0][2] * vector.z,
				matrix[1][0] * vector.x + matrix[1][1] * vector.y + matrix[1][2] * vector.z,
				matrix[2][0] * vector.x + matrix[2][1] * vector.y + matrix[2][2] * vector.z);
	}
	// public static Vector3d computeNormal(List<Vertex> vertices) {
	// Vector3d normal = new Vector3d(0, 0, 0);
	// int n = vertices.size();
	//
	// for (int i = 0; i < n; i++) {
	// Vector3d current = vertices.get(i).pos;
	// Vector3d next = vertices.get((i + 1) % n).pos;
	//
	// normal.x += (current.y - next.y) * (current.z + next.z);
	// normal.y += (current.z - next.z) * (current.x + next.x);
	// normal.z += (current.x - next.x) * (current.y + next.y);
	// }
	//
	// Vector3d normalized = normal.normalized();
	// // If Newell's method fails, try finding three non-collinear points
	// double lengthSquared = normal.lengthSquared();
	// double d = EPSILON * EPSILON;
	// if (lengthSquared < d) { // Adjust this epsilon as needed
	// for (int i = 0; i < n - 2; i++) {
	// Vector3d a = vertices.get(i).pos;
	// for (int j = i + 1; j < n - 1; j++) {
	// Vector3d b = vertices.get(j).pos;
	// for (int k = j + 1; k < n; k++) {
	// Vector3d c = vertices.get(k).pos;
	// normal = b.minus(a).cross(c.minus(a));
	// lengthSquared = normal.lengthSquared();
	// if (lengthSquared > d) { // Non-zero normal found
	// return normal.normalized();
	// }
	// }
	// }
	// }
	// }
	//
	// // If all else fails, return a default normal (e.g., in the z direction)
	// lengthSquared = normal.lengthSquared();
	//
	// if (lengthSquared < Double.MIN_VALUE*10) {
	// throw new NumberFormatException("This set of points is not a valid polygon");
	// }
	// if(normalized.lengthSquared()<EPSILON)
	// throw new NumberFormatException("Invalid Normalized Values!");
	// return normalized;
	// }

	/*
	 * (non-Javadoc)
	 *
	 * @see java.lang.Object#clone()
	 */
	@Override
	public Plane clone() {
		return new Plane(getNormal().clone(), getDist());
	}

	/**
	 * Flips this plane.
	 */
	public void flip() {
		setNormal(getNormal().negated());
		setDist(-getDist());
	}

	public static IPolygonDebugger getDebugger() {
		return debugger;
	}

	public static void setDebugger(IPolygonDebugger debugger) {
		Plane.debugger = debugger;
	}

	public static boolean isUseDebugger() {
		return useDebugger;
	}

	public static void setUseDebugger(boolean useDebugger) {
		Plane.useDebugger = useDebugger;
	}

	public Vector3d getNormal() {
		return normal;
	}

	public void setNormal(Vector3d normal) {
		if (Double.isFinite(normal.x) && Double.isFinite(normal.y) && Double.isFinite(normal.z)) {
			if (Vector3d.ZERO.equals(normal)) {
				throw new NumberFormatException("Normal is zero!");
			}
			this.normal = normal.normalized();
		} else {

			NumberFormatException numberFormatException = new NumberFormatException();
			// numberFormatException.printStackTrace();
			throw numberFormatException;
		}
	}

	public double getDist() {
		return dist;
	}

	public void setDist(double dist) {
		if (Double.isFinite(dist))
			this.dist = dist;
		else {

			NumberFormatException numberFormatException = new NumberFormatException();
			// numberFormatException.printStackTrace();
			throw numberFormatException;
		}
	}

	public static double getEPSILON() {
		return EPSILON;
	}

	public static void setEpsilon(double ePSILON) {
		EPSILON = ePSILON;
	}

	@Override
	public String toString() {
		return "Normal" + normal + " distance " + dist;
	}

	public static double getEPSILON_Point() {
		return EPSILON_Point;
	}

	public static void setEPSILON_Point(double ePSILON_Point) {
		EPSILON_Point = ePSILON_Point;
	}

	public double getLengthSquared() {
		return lengthSquared;
	}

	public void setLengthSquared(double lengthSquared) {
		this.lengthSquared = lengthSquared;
	}

}
