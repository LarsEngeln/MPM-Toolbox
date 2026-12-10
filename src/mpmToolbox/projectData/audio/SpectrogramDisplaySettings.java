package mpmToolbox.projectData.audio;

import murs.spectrogram.LogSpectrogram;
import murs.utils.ColorGradient;
import meico.supplementary.ColorCoding;

import java.awt.image.BufferedImage;
import java.util.concurrent.CancellationException;

/**
 * Immutable display transfer function, independent of the spectral analysis.
 * @author Lars Engeln
 */
public final class SpectrogramDisplaySettings {
    /**
     * Provides the color palettes available for spectrogram rendering.
     */
    public enum Palette {
        INFERNO(ColorCoding.INFERNO), MAGMA(ColorCoding.MAGMA), PLASMA(ColorCoding.PLASMA),
        VIRIDIS(ColorCoding.VIRIDIS), CIVIDIS(ColorCoding.CIVIDIS), TWILIGHT(ColorCoding.TWILIGHT),
        TURBO(ColorCoding.TURBO), PAINTER(painterColors());

        private final float[][] colors;

        /**
         * Associates a palette with its sampled colors.
         * @param colors RGB samples ordered by intensity
         */
        Palette(float[][] colors) {
            this.colors = colors;
        }

        /**
         * Creates a color lookup using this palette.
         * @return color coding for normalized intensities
         */
        public ColorCoding createColorCoding() {
            return new ColorCoding(colors);
        }

        /**
         * Samples the Painter gradient at evenly spaced intensities.
         * @return RGB samples from minimum to maximum intensity
         */
        private static float[][] painterColors() {
            ColorGradient gradient = ColorGradient.createPainter();
            float[][] colors = new float[101][];
            for (int i = 0; i < colors.length; ++i)
                colors[i] = gradient.getColor(i / 100.0f).getRGBColorComponents(null);
            return colors;
        }
    }

    public final Palette palette;
    public final float lowestDecibel;
    public final float highestDecibel;
    public final float midRemap;

    /**
     * Defines a palette and a piecewise linear decibel-to-intensity mapping.
     * @param palette color palette used for rendering
     * @param lowestDecibel lower clipping bound in decibels
     * @param highestDecibel upper clipping bound in decibels
     * @param midRemap output intensity at the center of the decibel range
     * @throws IllegalArgumentException if the palette is null, bounds are not finite and ordered, or the midpoint is outside [0, 1]
     */
    public SpectrogramDisplaySettings(Palette palette, float lowestDecibel, float highestDecibel, float midRemap) {
        if (palette == null || !Float.isFinite(lowestDecibel) || !Float.isFinite(highestDecibel)
                || lowestDecibel >= highestDecibel || !Float.isFinite(midRemap) || midRemap < 0 || midRemap > 1)
            throw new IllegalArgumentException("Display range must be ordered. Midpoint must be in [0, 1]");
        this.palette = palette;
        this.lowestDecibel = lowestDecibel;
        this.highestDecibel = highestDecibel;
        this.midRemap = midRemap;
    }

    /**
     * Creates the default Inferno display with a linear mapping from -120 to 0 dB.
     * @return default display settings
     */
    public static SpectrogramDisplaySettings defaults() {
        return new SpectrogramDisplaySettings(Palette.INFERNO, -120, 0, 0.5f);
    }

    /**
     * Clips a decibel value to the display range and maps it through the configured midpoint.
     * @param decibel magnitude in decibels
     * @return normalized display intensity
     */
    public float map(float decibel) {
        float value = Math.max(0, Math.min(1, (decibel - lowestDecibel) / (highestDecibel - lowestDecibel)));
        return value <= 0.5f ? value * 2 * midRemap : midRemap + (value - 0.5f) * 2 * (1 - midRemap);
    }

    /**
     * Converts a magnitude to a palette color, using black at or below the lower bound.
     * @param decibel magnitude in decibels
     * @param colors palette lookup for normalized intensities
     * @return packed RGB color value
     */
    public int rgb(float decibel, ColorCoding colors) {
        return decibel <= lowestDecibel ? 0 : colors.getColor(map(decibel)).getRGB();
    }

    /**
     * Renders frames from left to right and frequency bins from bottom to top.
     * @param data logarithmic spectrogram containing decibel values
     * @return RGB image, or a 1-by-1 black image when no frames are present
     * @throws IllegalArgumentException if the spectrogram is not in decibels
     * @throws CancellationException if the rendering thread is interrupted
     */
    public BufferedImage render(LogSpectrogram data) {
        if (!data.isDecibels())
            throw new IllegalArgumentException("Display settings require decibel spectrogram data");
        if (data.getFrameCount() == 0)
            return new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        BufferedImage image = new BufferedImage(data.getFrameCount(), data.getBinCount(), BufferedImage.TYPE_INT_RGB);
        ColorCoding colors = palette.createColorCoding();
        for (int bin = 0; bin < data.getBinCount(); ++bin) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException();
            for (int frame = 0; frame < data.getFrameCount(); ++frame)
                image.setRGB(frame, data.getBinCount() - 1 - bin, rgb(data.getDecibel(frame, bin), colors));
        }
        return image;
    }
}
