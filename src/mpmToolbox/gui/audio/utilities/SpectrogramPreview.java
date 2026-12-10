package mpmToolbox.gui.audio.utilities;

import meico.supplementary.ColorCoding;
import mpmToolbox.projectData.audio.SpectrogramDisplaySettings;
import murs.spectrogram.LogSpectrogram;
import murs.utils.ColorGradient;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;

/**
 * Bounded, downsampled preview. Calculation threads submit rows; the EDT renders them.
 * @author Lars Engeln
 */
class SpectrogramPreview extends JPanel {
    private static final int MAX_WIDTH = 1000;
    private static final int MAX_HEIGHT = 480;
    private static final float LOWEST_DECIBEL = LogSpectrogram.lowestDecibel();
    private final boolean normalize;
    private final ColorGradient colors = ColorGradient.createInferno();
    private float[][] magnitudes;
    private int frequencyBins;
    private int[] sourceBins;
    private boolean dirty;
    private BufferedImage image;
    private SpectrogramDisplaySettings displaySettings;

    /**
     * Creates a preview with bounded image dimensions.
     * @param normalize whether to scale fallback intensities to the brightest preview pixel
     */
    SpectrogramPreview(boolean normalize) {
        this.normalize = normalize;
        this.setPreferredSize(new Dimension(MAX_WIDTH, MAX_HEIGHT));
        this.setBackground(Color.BLACK);
    }

    /**
     * Updates the display mapping used for incoming rows and the palette used when rendering.
     * @param settings display mapping, or null to use the fallback mapping
     */
    synchronized void setDisplaySettings(SpectrogramDisplaySettings settings) {
        this.displaySettings = settings;
    }

    /**
     * Downsamples one completed frequency row into the preview, retaining peak values per pixel.
     * @param bin frequency-bin index in the short-pass grid
     * @param totalBins callback total, used only on the first row to size the frequency grid
     * @param row decibel values in frame order
     */
    synchronized void acceptRow(int bin, int totalBins, float[] row) {
        if (magnitudes == null) {
            frequencyBins = totalBins;
            magnitudes = new float[Math.min(MAX_HEIGHT, frequencyBins)][Math.min(MAX_WIDTH, row.length)];
            sourceBins = new int[magnitudes.length];
            java.util.Arrays.fill(sourceBins, -1);
        }
        int y = magnitudes.length - 1 - (int) ((long) bin * magnitudes.length / frequencyBins);
        // Keep one deterministic representative when multiple bins share a preview pixel.
        if (sourceBins[y] > bin)
            return;
        sourceBins[y] = bin;
        float[] target = magnitudes[y];
        java.util.Arrays.fill(target, 0.0f);
        for (int frame = 0; frame < row.length; ++frame) {
            int x = (int) ((long) frame * target.length / row.length);
            float value = displaySettings == null ? Math.max(0.0f,
                    (row[frame] - LOWEST_DECIBEL) / -LOWEST_DECIBEL) : displaySettings.map(row[frame]);
            target[x] = Math.max(target[x], value);
        }
        dirty = true;
    }

    /**
     * Renders pending rows on the event dispatch thread and schedules a repaint.
     */
    synchronized void refresh() {
        if (!dirty)
            return;
        float max = 0.0f;
        for (float[] row : magnitudes)
            for (float value : row)
                max = Math.max(max, value);

        image = new BufferedImage(magnitudes[0].length, magnitudes.length, BufferedImage.TYPE_INT_RGB);
        ColorCoding palette = displaySettings == null ? null : displaySettings.palette.createColorCoding();
        for (int y = 0; y < magnitudes.length; ++y) {
            if (sourceBins[y] < 0)
                continue;
            for (int x = 0; x < magnitudes[y].length; ++x) {
                float value = magnitudes[y][x];
                if (displaySettings == null && normalize && max > 0.0f)
                    value /= max;
                value = Math.min(1.0f, value);
                image.setRGB(x, y, value == 0.0f ? 0
                        : (palette == null ? colors.getColor(value) : palette.getColor(value)).getRGB());
            }
        }
        dirty = false;
        repaint();
    }

    /**
     * Draws the latest preview image scaled to fit the panel.
     * @param g graphics context used for painting
     */
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (image != null)
            g.drawImage(image, 0, 0, getWidth(), getHeight(), null);
    }
}
