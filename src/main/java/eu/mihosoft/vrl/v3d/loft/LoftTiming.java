package eu.mihosoft.vrl.v3d.loft;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/** Thread-confined, opt-in stage events; listeners own clocks and reporting. */
public final class LoftTiming {
	private static final ThreadLocal<Optional<Consumer<String>>> LISTENER = ThreadLocal.withInitial(Optional::empty);

	private LoftTiming() {
	}

	/** Installs a listener until closed; sessions must be closed on their creating thread in nesting order. */
	public static Session listen(Consumer<String> listener) {
		return new Session(Objects.requireNonNull(listener, "listener"));
	}

	public static Scope section(String label) {
		return new Scope(Objects.requireNonNull(label, "label"), LISTENER.get());
	}

	public static final class Session implements AutoCloseable {
		private final Optional<Consumer<String>> previous;
		private boolean closed;

		private Session(Consumer<String> listener) {
			previous = LISTENER.get();
			LISTENER.set(Optional.of(listener));
		}

		@Override
		public void close() {
			if (!closed) {
				closed = true;
				if (previous.isPresent())
					LISTENER.set(previous);
				else
					LISTENER.remove();
			}
		}
	}

	/** Captures its listener so BEGIN and END always target the same report. */
	public static final class Scope implements AutoCloseable {
		private final String label;
		private final Optional<Consumer<String>> listener;
		private boolean closed;

		private Scope(String label, Optional<Consumer<String>> listener) {
			this.label = label;
			this.listener = listener;
			listener.ifPresent(value -> value.accept("BEGIN " + label));
		}

		@Override
		public void close() {
			if (!closed) {
				closed = true;
				listener.ifPresent(value -> value.accept("END " + label));
			}
		}
	}
}
