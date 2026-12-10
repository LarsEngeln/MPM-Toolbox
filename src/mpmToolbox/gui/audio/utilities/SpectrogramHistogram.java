package mpmToolbox.gui.audio.utilities;

import murs.spectrogram.LogSpectrogram;
import mpmToolbox.projectData.audio.SpectrogramDisplaySettings;
import mpmToolbox.projectData.audio.SpectrogramImage;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

/**
 * Distribution and horizontally draggable display range and midpoint handles.
 * @author Lars Engeln
 */
class SpectrogramHistogram extends JPanel {
    /**
     * Summarizes decibel values as statistics and histogram buckets.
     */
    static final class Distribution {
        final long[] counts = new long[256];
        final float min;
        final float max;
        final double average;
        final float axisMin;
        final float axisMax;

        /**
         * Fits display bounds to the observed range and places the midpoint at the average.
         * @param palette color palette to retain
         * @return display settings with a nonzero range even for constant input
         */
        SpectrogramDisplaySettings displaySettings(SpectrogramDisplaySettings.Palette palette) {
            if (min == max)
                return new SpectrogramDisplaySettings(palette, min - 0.05f, max + 0.05f, 0.5f);
            float mid = (float) Math.max(0, Math.min(1, (average - min) / (max - min)));
            return new SpectrogramDisplaySettings(palette, min, max, mid);
        }

        /**
         * Measures every frame and frequency bin in the analysis data.
         * @param data logarithmic spectrogram to sample in decibels
         * @throws CancellationException if the sampling thread is interrupted
         */
        Distribution(LogSpectrogram data) {
            this(consumer -> {
                for (int bin = 0; bin < data.getBinCount(); ++bin) {
                    if (Thread.currentThread().isInterrupted())
                        throw new CancellationException();
                    for (int frame = 0; frame < data.getFrameCount(); ++frame)
                        consumer.accept(data.getDecibel(frame, bin));
                }
            });
        }

        /**
         * Measures the visible magnitudes of a spectrogram, including its regional patches.
         * @param image spectrogram image supplying visible magnitudes
         */
        Distribution(SpectrogramImage image) {
            this(image::forEachVisibleMagnitude);
        }

        /**
         * Collects summary statistics on the first pass and fills histogram buckets on the second.
         * @param visit traversal that supplies each decibel value to a consumer on each pass
         */
        private Distribution(Consumer<java.util.function.DoubleConsumer> visit) {
            long[] count = {0};
            double[] sum = {0};
            double[] range = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
            visit.accept(value -> {
                range[0] = Math.min(range[0], value);
                range[1] = Math.max(range[1], value);
                sum[0] += value;
                ++count[0];
            });
            min = count[0] == 0 ? -120 : (float) range[0];
            max = count[0] == 0 ? 0 : (float) range[1];
            average = count[0] == 0 ? 0 : sum[0] / count[0];
            axisMin = Math.min(-120, min);
            axisMax = Math.max(0, max);
            visit.accept(value -> {
                int index = Math.min(255, Math.max(0, (int) (255 * (value - axisMin) / (axisMax - axisMin))));
                ++counts[index];
            });
        }
    }

    private Distribution distribution;
    private SpectrogramDisplaySettings settings = SpectrogramDisplaySettings.defaults();
    private final Consumer<SpectrogramDisplaySettings> onChange;
    private int dragging = -1;

    /**
     * Creates a histogram with draggable display-range and midpoint handles.
     * @param onChange callback receiving updated settings during a drag
     */
    SpectrogramHistogram(Consumer<SpectrogramDisplaySettings> onChange) {
        this.onChange = onChange;
        setPreferredSize(new Dimension(360, 140));
        setToolTipText("Drag the handles horizontally: low/high clip the dB range; the middle handle sets the mapped value of 0.5.");
        MouseAdapter mouse = new MouseAdapter() {
            /**
             * Determines which handle is being dragged, if any.
             * @param e mouse press event
             */
            @Override
            public void mousePressed(MouseEvent e) {
                if (!isEnabled())
                    return;
                int[] xs = {x(settings.lowestDecibel), x(settings.highestDecibel),
                        midpointX()};
                int[] ys = {bottom(), top(), y(0.5f)};
                double nearest = 18;
                for (int i = 0; i < xs.length; ++i) {
                    double distance = Math.hypot(e.getX() - xs[i], e.getY() - ys[i]);
                    if (distance < nearest) {
                        nearest = distance;
                        dragging = i;
                    }
                }
            }

            /**
             * Updates the dragged handle's position and notifies the callback.
             * @param e mouse drag event
             */
            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragging < 0 || !isEnabled())
                    return;
                float low = settings.lowestDecibel;
                float high = settings.highestDecibel;
                float mid = settings.midRemap;
                float db = axisMin() + (e.getX() - left()) * (axisMax() - axisMin()) / Math.max(1, right() - left());
                if (dragging == 0)
                    low = Math.max(axisMin(), Math.min(high - 0.1f, db));
                else if (dragging == 1)
                    high = Math.min(axisMax(), Math.max(low + 0.1f, db));
                else
                    mid = Math.max(0, Math.min(1, (db - low) / (high - low)));
                onChange.accept(new SpectrogramDisplaySettings(settings.palette, low, high, mid));
            }

            /**
             * Stops dragging when the mouse is released.
             * @param e mouse release event
             */
            @Override
            public void mouseReleased(MouseEvent e) {
                dragging = -1;
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    /**
     * Updates the histogram data and requests a repaint.
     * @param distribution magnitude distribution, or null when no data is available
     */
    void setDistribution(Distribution distribution) {
        this.distribution = distribution;
        repaint();
    }

    /**
     * Updates the displayed transfer curve and handle positions.
     * @param settings display settings to show
     */
    void setSettings(SpectrogramDisplaySettings settings) {
        this.settings = settings;
        repaint();
    }

    /**
     * Reserves space for labels to the left of the plot.
     * @return left plot edge in pixels
     */
    private int left() { return 45; }
    /**
     * Positions the plot edge inside the right panel margin.
     * @return right plot edge in pixels
     */
    private int right() { return getWidth() - 20; }
    /**
     * Reserves space for statistics above the plot.
     * @return top plot edge in pixels
     */
    private int top() { return 28; }
    /**
     * Reserves space for axis labels below the plot.
     * @return bottom plot edge in pixels
     */
    private int bottom() { return getHeight() - 32; }
    /**
     * Extends the lower axis bound to include the low display handle.
     * @return lower axis bound in decibels
     */
    private float axisMin() { return Math.min(settings.lowestDecibel, distribution == null ? -120 : distribution.axisMin); }
    /**
     * Extends the upper axis bound to include the high display handle.
     * @return upper axis bound in decibels
     */
    private float axisMax() { return Math.max(settings.highestDecibel, distribution == null ? 0 : distribution.axisMax); }
    /**
     * Projects a decibel value onto the horizontal axis.
     * @param db input value in decibels
     * @return horizontal position in panel pixels
     */
    private int x(float db) { return left() + Math.round((db - axisMin()) / (axisMax() - axisMin()) * (right() - left())); }
    /**
     * Projects a normalized value onto the vertical axis, with larger values higher up.
     * @param value normalized vertical value
     * @return vertical position in panel pixels
     */
    private int y(float value) { return bottom() - Math.round(value * (bottom() - top())); }
    /**
     * Locates the midpoint handle between the low and high decibel bounds.
     * @return horizontal position in panel pixels
     */
    private int midpointX() {
        return x(settings.lowestDecibel + settings.midRemap * (settings.highestDecibel - settings.lowestDecibel));
    }

    /**
     * Paints the magnitude distribution, statistics, and draggable transfer handles.
     * @param graphics graphics context used for painting
     */
    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setColor(Color.DARK_GRAY);
            g.fillRect(left(), top(), right() - left(), bottom() - top());
            if (distribution != null) {
                long maxCount = 1;
                for (long count : distribution.counts)
                    maxCount = Math.max(maxCount, count);
                g.setColor(new Color(105, 125, 145));
                for (int i = 0; i < distribution.counts.length; ++i) {
                    float db = distribution.axisMin + i * (distribution.axisMax - distribution.axisMin) / 256;
                    int x1 = x(db);
                    int x2 = x(db + (distribution.axisMax - distribution.axisMin) / 256);
                    int height = (int) (Math.log1p(distribution.counts[i]) / Math.log1p(maxCount) * (bottom() - top()));
                    g.fillRect(x1, bottom() - height, Math.max(1, x2 - x1), height);
                }
                g.setColor(getForeground());
                g.drawString(String.format(Locale.ROOT, "Min %.1f dB    Avg %.1f dB    Max %.1f dB",
                        distribution.min, distribution.average, distribution.max), left(), 17);
                g.setColor(Color.LIGHT_GRAY);
                int avgX = x((float) distribution.average);
                g.drawLine(avgX, top(), avgX, bottom());
            } else {
                g.setColor(getForeground());
                g.drawString("Compute a spectrogram to inspect its magnitude distribution.", left(), 17);
            }
            int lowX = x(settings.lowestDecibel);
            int highX = x(settings.highestDecibel);
            int midX = midpointX();
            int midY = y(0.5f);
            g.setColor(isEnabled() ? Color.ORANGE : Color.GRAY);
            g.drawLine(lowX, bottom(), midX, midY);
            g.drawLine(midX, midY, highX, top());
            g.fillOval(lowX - 6, bottom() - 6, 12, 12);
            g.fillOval(highX - 6, top() - 6, 12, 12);
            g.fillOval(midX - 6, midY - 6, 12, 12);
            g.setColor(getForeground());
            g.drawString(String.format(Locale.ROOT, "%.1f dB", axisMin()), left(), getHeight() - 9);
            g.drawString(String.format(Locale.ROOT, "%.1f dB", axisMax()), right() - 55, getHeight() - 9);
        } finally {
            g.dispose();
        }
    }
}
