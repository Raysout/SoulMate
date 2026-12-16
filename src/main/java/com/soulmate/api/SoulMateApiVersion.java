package com.soulmate.api;

/**
 * Semantic version of SoulMate's public Addon API.
 */
public record SoulMateApiVersion(int major, int minor, int patch) implements Comparable<SoulMateApiVersion> {
	public static final SoulMateApiVersion CURRENT = new SoulMateApiVersion(1, 0, 0);

	public boolean isCompatibleWith(SoulMateApiVersion minimumRequired) {
		if (minimumRequired == null) {
			return true;
		}
		return this.major == minimumRequired.major && this.compareTo(minimumRequired) >= 0;
	}

	@Override
	public int compareTo(SoulMateApiVersion o) {
		int cmp = Integer.compare(this.major, o.major);
		if (cmp != 0) {
			return cmp;
		}
		cmp = Integer.compare(this.minor, o.minor);
		return cmp != 0 ? cmp : Integer.compare(this.patch, o.patch);
	}

	@Override
	public String toString() {
		return major + "." + minor + "." + patch;
	}
}
