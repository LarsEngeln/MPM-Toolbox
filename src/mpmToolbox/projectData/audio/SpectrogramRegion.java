package mpmToolbox.projectData.audio;

/**
 * Spectrogram selection with a half-open time interval and inclusive frequency bounds.
 * @author Lars Engeln
 */
public final class SpectrogramRegion {
    public final double startTime;
    public final double endTime;
    public final double minFrequency;
    public final double maxFrequency;

    /**
     * Creates a region with nonnegative time bounds and positive frequency bounds.
     * @param startTime inclusive start time in seconds
     * @param endTime exclusive end time in seconds
     * @param minFrequency inclusive lower frequency in hertz
     * @param maxFrequency inclusive upper frequency in hertz
     * @throws IllegalArgumentException if any bound is nonfinite, out of range, or not strictly ordered within its interval
     */
    public SpectrogramRegion(double startTime, double endTime, double minFrequency, double maxFrequency) {
        if (!Double.isFinite(startTime) || !Double.isFinite(endTime) || startTime < 0 || startTime >= endTime
                || !Double.isFinite(minFrequency) || !Double.isFinite(maxFrequency)
                || minFrequency <= 0 || minFrequency >= maxFrequency)
            throw new IllegalArgumentException("Invalid spectrogram selection");
        this.startTime = startTime;
        this.endTime = endTime;
        this.minFrequency = minFrequency;
        this.maxFrequency = maxFrequency;
    }

    /**
     * Checks whether a time-frequency point is within this region.
     * @param time time in seconds
     * @param frequency frequency in hertz
     * @return true when the point falls within both intervals
     */
    public boolean contains(double time, double frequency) {
        return time >= startTime && time < endTime && frequency >= minFrequency && frequency <= maxFrequency;
    }
}
