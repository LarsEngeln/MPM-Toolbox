package mpmToolbox.projectData.audio;

import murs.spectrogram.LogSpectrogram;

/** Reconstitutes a logarithmic spectrogram without recomputing the analysis. */
public final class StoredLogSpectrogram extends LogSpectrogram {
    private final double[] times;

    /**
     * Reconstructs a logarithmic spectrogram from stored axes and magnitudes.
     * @param times frame times in seconds
     * @param frequencies bin frequencies in hertz
     * @param values magnitude rows indexed by frequency bin and then by frame
     * @param decibels whether the stored magnitudes are in decibels
     */
    public StoredLogSpectrogram(double[] times, double[] frequencies, float[][] values, boolean decibels) {
        super(1.0, 1, times.length, frequencies, values, decibels);
        this.times = times;
    }

    /**
     * Uses the stored time for a frame instead of deriving it from a uniform step.
     * @param frame zero-based frame index
     * @return stored frame time in seconds
     */
    @Override
    public double getTime(int frame) {
        return times[frame];
    }
}
