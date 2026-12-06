package eu.mihosoft.vrl.v3d.loft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class LoftTimingTest {
	@Test
	public void nestedScopesAreBalancedOnFailure() {
		List<String> events = new ArrayList<>();
		IllegalArgumentException failure = new IllegalArgumentException("geometry");
		try (LoftTiming.Session session = LoftTiming.listen(events::add)) {
			try (LoftTiming.Scope outer = LoftTiming.section("outer")) {
				try (LoftTiming.Scope inner = LoftTiming.section("inner")) {
					throw failure;
				}
			} catch (IllegalArgumentException actual) {
				assertTrue(actual == failure);
			}
		}
		assertEquals(Arrays.asList("BEGIN outer", "BEGIN inner", "END inner", "END outer"), events);
	}

	@Test
	public void nestedSessionsRestoreListenersAndCloseIsIdempotent() {
		List<String> outer = new ArrayList<>(), inner = new ArrayList<>();
		try (LoftTiming.Session session = LoftTiming.listen(outer::add)) {
			LoftTiming.Scope scope = LoftTiming.section("captured");
			try (LoftTiming.Session nested = LoftTiming.listen(inner::add)) {
				scope.close();
				scope.close();
				try (LoftTiming.Scope ignored = LoftTiming.section("nested")) {
				}
				nested.close();
			}
			try (LoftTiming.Scope ignored = LoftTiming.section("restored")) {
			}
		}
		try (LoftTiming.Scope ignored = LoftTiming.section("disabled")) {
		}
		assertEquals(Arrays.asList("BEGIN captured", "END captured", "BEGIN restored", "END restored"), outer);
		assertEquals(Arrays.asList("BEGIN nested", "END nested"), inner);
	}

	@Test
	public void listenersAreThreadLocalAndNotInherited() throws InterruptedException {
		List<String> parent = new ArrayList<>(), child = new ArrayList<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		try (LoftTiming.Session session = LoftTiming.listen(parent::add)) {
			Thread thread = new Thread(() -> {
				try {
					try (LoftTiming.Scope ignored = LoftTiming.section("notInherited")) {
					}
					try (LoftTiming.Session own = LoftTiming.listen(child::add);
							LoftTiming.Scope ignored = LoftTiming.section("child")) {
					}
					try (LoftTiming.Scope ignored = LoftTiming.section("disabledAgain")) {
					}
				} catch (Throwable error) {
					failure.set(error);
				}
			});
			thread.start();
			thread.join();
			if (failure.get() != null)
				throw new AssertionError(failure.get());
			try (LoftTiming.Scope ignored = LoftTiming.section("parent")) {
			}
		}
		assertEquals(Arrays.asList("BEGIN parent", "END parent"), parent);
		assertEquals(Arrays.asList("BEGIN child", "END child"), child);
	}

	@Test
	public void failedNestedSessionRestoresOuterListener() {
		List<String> events = new ArrayList<>();
		try (LoftTiming.Session session = LoftTiming.listen(events::add)) {
			try (LoftTiming.Session nested = LoftTiming.listen(message -> {
			})) {
				throw new IllegalStateException("failure");
			} catch (IllegalStateException expected) {
				try (LoftTiming.Scope ignored = LoftTiming.section("restored")) {
				}
			}
		}
		assertEquals(Arrays.asList("BEGIN restored", "END restored"), events);
	}

	@Test
	public void disabledScopeDoesNotAcquireLaterListener() {
		List<String> events = new ArrayList<>();
		LoftTiming.Scope disabled = LoftTiming.section("disabled");
		try (LoftTiming.Session session = LoftTiming.listen(events::add)) {
			disabled.close();
		}
		assertTrue(events.isEmpty());
	}

	@Test
	public void rejectsNullListenerWithoutReplacingCurrentListener() {
		List<String> events = new ArrayList<>();
		try (LoftTiming.Session session = LoftTiming.listen(events::add)) {
			try {
				LoftTiming.listen(null);
				fail("Expected null listener rejection");
			} catch (NullPointerException expected) {
				try (LoftTiming.Scope ignored = LoftTiming.section("retained")) {
				}
			}
		}
		assertEquals(Arrays.asList("BEGIN retained", "END retained"), events);
	}
}
