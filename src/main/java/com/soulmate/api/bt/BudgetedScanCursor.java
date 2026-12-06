package com.soulmate.api.bt;

/**
 * Resumable, nearest-first 3D scan cursor for {@code BudgetedBlockScanner}.
 * Expands outward in Chebyshev rings {@code r = 0..radiusH} around the companion so nearby trees/blocks
 * are discovered on the very first budgeted BT tick instead of scanning far corners first.
 */
public final class BudgetedScanCursor {
	private final int centerX;
	private final int centerY;
	private final int centerZ;
	private final int radiusH;
	private final int radiusV;
	private final int[] dyOrder;

	private int ring = 0;
	private int dyIndex = 0;
	private int dx = 0;
	private int dz = 0;
	private boolean completed = false;

	public BudgetedScanCursor(int centerX, int centerY, int centerZ, int radiusH, int radiusV) {
		this.centerX = centerX;
		this.centerY = centerY;
		this.centerZ = centerZ;
		this.radiusH = Math.max(1, radiusH);
		this.radiusV = Math.max(0, radiusV);
		this.dyOrder = buildDyOrder(this.radiusV);
	}

	private static int[] buildDyOrder(int rV) {
		int[] order = new int[2 * rV + 1];
		order[0] = 0;
		int idx = 1;
		for (int d = 1; d <= rV; d++) {
			order[idx++] = d;
			order[idx++] = -d;
		}
		return order;
	}

	public boolean isCompleted() {
		return completed;
	}

	public int currentX() {
		return centerX + dx;
	}

	public int currentY() {
		return centerY + dyOrder[dyIndex];
	}

	public int currentZ() {
		return centerZ + dz;
	}

	/**
	 * Advances cursor to the next cell on the current Chebyshev ring (or next vertical layer / ring).
	 * Visits every cell in {@code [-radiusH..radiusH] x [-radiusV..radiusV] x [-radiusH..radiusH]} exactly once.
	 */
	public boolean advance() {
		if (completed) {
			return false;
		}
		if (ring == 0) {
			return advanceLayerOrRing();
		}

		// Walk only perimeter cells of square [-ring..ring] x [-ring..ring]:
		// Top/bottom edges (dx == -ring or dx == ring): step dz by 1;
		// Side edges (|dx| < ring): jump dz from -ring directly to +ring.
		if (dx == -ring || dx == ring) {
			dz++;
			if (dz <= ring) {
				return true;
			}
		} else if (dz == -ring) {
			dz = ring;
			return true;
		}

		dx++;
		if (dx <= ring) {
			dz = -ring;
			return true;
		}
		return advanceLayerOrRing();
	}

	private boolean advanceLayerOrRing() {
		dyIndex++;
		if (dyIndex < dyOrder.length) {
			dx = -ring;
			dz = -ring;
			return true;
		}
		ring++;
		if (ring > radiusH) {
			completed = true;
			return false;
		}
		dyIndex = 0;
		dx = -ring;
		dz = -ring;
		return true;
	}

	public void reset() {
		this.ring = 0;
		this.dyIndex = 0;
		this.dx = 0;
		this.dz = 0;
		this.completed = false;
	}
}
