package dev.oculifelis.runicarrays.client;

/** Shared local-space dimensions and motion of device spell circles. */
public final class CircleGeometry {
    private CircleGeometry() {}

    // Keep both layers between the socket (16 px) and the bobbing capstone tip (19.5 px).
    public static final double PYLON_HEIGHT = 1.10;
    public static final double NODE_OFFSET = 5.0 / 16.0; // one pixel clear of the face in any orientation
    public static final double CORE_OFFSET = 0.02;
    // The widest shipped marker halo sweeps 2.54 blocks from centre at the corners.
    public static final double MARKER_PADDING = 2.5;

    // Pocket Arrays keep a steady halo. Nest it between tiers, below crouching eye height.
    public static final double MARKER_HALO_OFFSET = 0.15;

    public static double markerHeight(double ticks, int tier) {
        return 0.14 + tier * 0.42 + Math.sin(ticks * 0.12 + tier) * 0.04;
    }

    public static double pylonBob(double ticks) {
        return Math.sin(ticks * (Math.PI * 2.0 / 60.0)) * 0.045;
    }

    public static double haloOffset(float bloom) {
        return 2 * CORE_OFFSET + (1.0 - bloom) * (0.75 - 2 * CORE_OFFSET);
    }

    /** Reduce before converting to float so old worlds retain fractional-tick motion. */
    public static float angle(double ticks, double speed) {
        return (float) ((ticks * speed) % 360.0);
    }
}
