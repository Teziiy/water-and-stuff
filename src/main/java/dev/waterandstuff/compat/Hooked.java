package dev.waterandstuff.compat;

/** Worn by every class of another mod that our hooks went into. A class without it has changed and does not know us. */
public interface Hooked {
	static boolean all(Class<?>... classes) {
		for (Class<?> c : classes) {
			if (!Hooked.class.isAssignableFrom(c)) {
				return false;
			}
		}
		return true;
	}
}
