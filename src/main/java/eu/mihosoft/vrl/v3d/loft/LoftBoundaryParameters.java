package eu.mihosoft.vrl.v3d.loft;

import eu.mihosoft.vrl.v3d.Plane;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Keeps short original edges representable when mapped onto a smaller perimeter. */
final class LoftBoundaryParameters {
	private LoftBoundaryParameters() {
	}

	static void resolve(double[] knots, double smallerPerimeter) {
		// Coordinate-wise duplicates have a sqrt(3)*epsilon diagonal; reserve endpoint rounding;
		double minimum = Math.nextUp(Math.sqrt(3) * Plane.getEPSILON() / smallerPerimeter + 2 * Math.ulp(1.0));
		int count = knots.length - 1;
		boolean required = false;
		for (int i = 0; i < count; i++)
			required |= knots[i + 1] - knots[i] < minimum;
		if (!required)
			return;
		BigDecimal bound = new BigDecimal(minimum);
		BigDecimal remaining = BigDecimal.ONE.subtract(bound.multiply(BigDecimal.valueOf(count)));
		if (remaining.signum() <= 0)
			throw new IllegalArgumentException("Boundary has too many knots for representable correspondence");
		// Total raw weight is at most 1 + count * floor; retain the minimum after normalization;
		BigDecimal floor = bound.divide(remaining, new MathContext(34, RoundingMode.CEILING));
		BigDecimal[] intervals = new BigDecimal[count];
		BigDecimal total = BigDecimal.ZERO;
		for (int i = 0; i < count; i++) {
			intervals[i] = new BigDecimal(knots[i + 1]).subtract(new BigDecimal(knots[i])).max(floor);
			total = total.add(intervals[i]);
		}
		// Exact prefix sums avoid accumulating rounding error into the final cyclic interval;
		BigDecimal prefix = BigDecimal.ZERO;
		for (int i = 0; i < count; i++) {
			prefix = prefix.add(intervals[i]);
			knots[i + 1] = prefix.divide(total, MathContext.DECIMAL128).doubleValue();
		}
	}
}
