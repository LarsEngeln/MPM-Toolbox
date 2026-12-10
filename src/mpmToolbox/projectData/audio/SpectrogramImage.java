package mpmToolbox.projectData.audio;

import murs.spectrogram.Window.Type;
import murs.spectrogram.LogSpectrogram;
import mpmToolbox.supplementary.Tools;
import nu.xom.Attribute;
import nu.xom.Element;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.util.function.DoubleConsumer;
import java.util.concurrent.CancellationException;

/**
 * This class is basically a BufferedImage with some additional information about the spectrogram metrics.
 * @author Axel Berndt
 */
public class SpectrogramImage extends BufferedImage {
    private LogSpectrogram logSpectrogram;
    private SpectrogramDisplaySettings displaySettings = SpectrogramDisplaySettings.defaults();
    private SpectrogramDisplaySettings renderedDisplaySettings = displaySettings;
    private final String legacyWindowFunction;
    private final int startOffsetSamples;
    private final Type analysisWindow;
    private final int binsPerSecond;
    private final int hopSize;
    private final float minFrequency;
    private final float maxFrequency;
    private final int binsPerSemitone;
    private final double shortWindowScale;
    private final double longWindowScale;
    public final boolean normalize;
    private File file = null;
    private final ArrayList<Patch> patches = new ArrayList<>();
    private double timeExtent;
    private double sampleRate;

    /**
     * Represents a region of the spectrogram with its own analysis data and rendered image.
     * @author Lars Engeln
     */
    static final class Patch {
        final LogSpectrogram data;
        final SpectrogramRegion region;
        final BufferedImage rendered;
        final double firstTime;
        final double frameStep;
        final Type window;
        final int hopSize;
        final int binsPerSemitone;
        final double shortWindowScale;
        final double longWindowScale;
        final double sampleRate;

        /**
         * Creates a patch for a region of the spectrogram.
         * @param data analysis data for the region, or null if only the rendered image is available
         * @param region time and frequency range of the patch
         * @param rendered rendered image for the patch
         * @param firstTime time of the first frame in seconds
         * @param frameStep time step between frames in seconds
         * @param window window type used for analysis
         * @param hopSize hop size in samples used for analysis
         * @param binsPerSemitone number of bins per semitone used for analysis
         * @param shortWindowScale short window scale used for analysis
         * @param longWindowScale long window scale used for analysis
         * @param sampleRate sample rate in Hz used for analysis
         */
        Patch(LogSpectrogram data, SpectrogramRegion region, BufferedImage rendered, double firstTime, double frameStep,
              Type window, int hopSize, int binsPerSemitone, double shortWindowScale, double longWindowScale,
              double sampleRate) {
            this.data = data;
            this.region = region;
            this.rendered = rendered;
            this.firstTime = firstTime;
            this.frameStep = frameStep;
            this.window = window;
            this.hopSize = hopSize;
            this.binsPerSemitone = binsPerSemitone;
            this.shortWindowScale = shortWindowScale;
            this.longWindowScale = longWindowScale;
            this.sampleRate = sampleRate;
        }
    }
//    private final int[] sampleLookup;

    /**
     * Creates a spectrogram image from a BufferedImage and its analysis metrics.
     * @param buffer BufferedImage representing the spectrogram
     * @param binsPerSecond number of time frames per second
     * @param hopSize hop size in samples
     * @param minFrequency minimum frequency in Hz
     * @param maxFrequency maximum frequency in Hz
     * @param binsPerSemitone number of bins per semitone
     * @param normalize whether the spectrogram is normalized
     */
    public SpectrogramImage(BufferedImage buffer, int binsPerSecond, int hopSize, float minFrequency, float maxFrequency,
                            int binsPerSemitone, boolean normalize) {
        this(buffer, null, 0, null, binsPerSecond, hopSize, minFrequency, maxFrequency, binsPerSemitone,
                Double.NaN, Double.NaN, normalize);
    }

    /**
     * Creates a spectrogram image from a BufferedImage and its analysis metrics, including window function details.
     * @param buffer BufferedImage representing the spectrogram
     * @param legacyWindowFunction name of the legacy window function used for analysis
     * @param startOffsetSamples start offset in samples for the analysis
     * @param analysisWindow window type used for analysis
     * @param binsPerSecond number of time frames per second
     * @param hopSize hop size in samples
     * @param minFrequency minimum frequency in Hz
     * @param maxFrequency maximum frequency in Hz
     * @param binsPerSemitone number of bins per semitone
     * @param shortWindowScale short window scale used for analysis
     * @param longWindowScale long window scale used for analysis
     * @param normalize whether the spectrogram is normalized
     */
    private SpectrogramImage(BufferedImage buffer, String legacyWindowFunction, int startOffsetSamples,
                             Type analysisWindow, int binsPerSecond, int hopSize,
                             float minFrequency, float maxFrequency, int binsPerSemitone,
                             double shortWindowScale, double longWindowScale, boolean normalize) {
        super(buffer.getColorModel(), buffer.getRaster(), buffer.getColorModel().isAlphaPremultiplied(), null);

        this.legacyWindowFunction = legacyWindowFunction;
        this.startOffsetSamples = startOffsetSamples;
        this.analysisWindow = analysisWindow;
        this.binsPerSecond = binsPerSecond;
        this.hopSize = hopSize;
        this.minFrequency = minFrequency;
        this.maxFrequency = maxFrequency;
        this.binsPerSemitone = binsPerSemitone;
        this.shortWindowScale = shortWindowScale;
        this.longWindowScale = longWindowScale;
        this.normalize = normalize;

//        this.sampleLookup = new int[this.getWidth()];
//        for (int i = 0; i < this.sampleLookup.length; ++i)
//            this.sampleLookup[i] = i * this.hopSize;
    }

    /**
     * Creates a spectrogram image from a LogSpectrogram and its analysis metrics.
     * @param spectrogram LogSpectrogram representing the spectrogram
     * @param window window type used for analysis
     * @param binsPerSecond number of time frames per second
     * @param hopSize hop size in samples
     * @param minFrequency minimum frequency in Hz
     * @param maxFrequency maximum frequency in Hz
     * @param binsPerSemitone number of bins per semitone
     * @param shortWindowScale short window scale used for analysis
     * @param longWindowScale long window scale used for analysis
     * @param normalize whether the spectrogram is normalized
     */
    public SpectrogramImage(LogSpectrogram spectrogram, Type window, int binsPerSecond, int hopSize,
                            float minFrequency, float maxFrequency, int binsPerSemitone,
                            double shortWindowScale, double longWindowScale, boolean normalize) {
        this(spectrogram.toImage(normalize), null, 0, window, binsPerSecond, hopSize, minFrequency, maxFrequency,
                binsPerSemitone, shortWindowScale, longWindowScale, normalize);
        this.logSpectrogram = spectrogram;
        if (spectrogram.getFrameCount() > 1)
            this.sampleRate = hopSize / (spectrogram.getTime(1) - spectrogram.getTime(0));
    }

    /**
     * Checks if the spectrogram image has the same analysis metrics as specified.
     * @param window window type used for analysis
     * @param binsPerSecond number of time frames per second
     * @param hopSize hop size in samples
     * @param minFrequency minimum frequency in Hz
     * @param maxFrequency maximum frequency in Hz
     * @param binsPerSemitone number of bins per semitone
     * @param shortWindowScale short window scale used for analysis
     * @param longWindowScale long window scale used for analysis
     * @return true if the metrics match, false otherwise
     */
    public boolean sameMetrics(Type window, int binsPerSecond, int hopSize, float minFrequency,
                               float maxFrequency, int binsPerSemitone,
                               double shortWindowScale, double longWindowScale) {
        return this.patches.isEmpty() && this.analysisWindow == window
                && this.binsPerSecond == binsPerSecond
                && this.hopSize == hopSize
                && this.minFrequency == minFrequency
                && this.maxFrequency == maxFrequency
                && this.binsPerSemitone == binsPerSemitone
                && this.shortWindowScale == shortWindowScale
                && this.longWindowScale == longWindowScale;
    }

    /**
     * Returns the LogSpectrogram associated with this image, if available.
     * @return LogSpectrogram or null if not available
     */
    public LogSpectrogram getLogSpectrogram() {
        return this.logSpectrogram;
    }

    /**
     * Returns the number of bins per second for this spectrogram.
     * @return bins per second
     */
    public int getBinsPerSecond() {
        return binsPerSecond;
    }

    /**
     * Returns the hop size in samples for this spectrogram.
     * @return hop size in samples
     */
    public int getHopSize() {
        return hopSize;
    }

    /**
     * Returns the minimum frequency in Hz for this spectrogram.
     * @return minimum frequency in Hz
     */
    public SpectrogramDisplaySettings getDisplaySettings() {
        return this.displaySettings;
    }

    /**
     * Sets the display settings for rendering the spectrogram image.
     * @param settings SpectrogramDisplaySettings to be applied
     */
    public void setDisplaySettings(SpectrogramDisplaySettings settings) {
        if (settings == null)
            throw new IllegalArgumentException("Display settings are required");
        this.displaySettings = settings;
    }

    /**
     * Returns the rendered display settings for this spectrogram image.
     * @return rendered SpectrogramDisplaySettings
     */
    public boolean hasPendingDisplayRender() {
        return displaySettings != renderedDisplaySettings;
    }

    /**
     * Returns a new SpectrogramImage with the specified display settings applied.
     * @param settings SpectrogramDisplaySettings to be applied
     * @return new SpectrogramImage with updated display settings
     */
    public SpectrogramImage withDisplaySettings(SpectrogramDisplaySettings settings) {
        SpectrogramImage image = new SpectrogramImage(renderLayers(settings), this.legacyWindowFunction,
                this.startOffsetSamples,
                this.analysisWindow, this.binsPerSecond, this.hopSize,
                this.minFrequency, this.maxFrequency, this.binsPerSemitone,
                this.shortWindowScale, this.longWindowScale, false);
        image.logSpectrogram = this.logSpectrogram;
        image.displaySettings = settings;
        image.renderedDisplaySettings = settings;
        image.file = this.file;
        for (Patch patch : patches)
            image.patches.add(new Patch(patch.data, patch.region,
                    patch.data == null ? patch.rendered : settings.render(patch.data), patch.firstTime, patch.frameStep,
                    patch.window, patch.hopSize, patch.binsPerSemitone, patch.shortWindowScale,
                    patch.longWindowScale, patch.sampleRate));
        image.timeExtent = timeExtent;
        image.sampleRate = sampleRate;
        return image;
    }

    /**
     * Returns a new SpectrogramImage with the specified region added to the existing image.
     * @param data LogSpectrogram data for the region
     * @param region SpectrogramRegion defining the time and frequency range
     * @param hop hop size in samples for the region
     * @param sampleRate sample rate in Hz for the region
     * @param sampleCount total number of samples in the audio
     * @param window window type used for analysis of the region
     * @param bins number of bins per semitone for the region
     * @param shortScale short window scale used for analysis of the region
     * @param longScale long window scale used for analysis of the region
     * @return new SpectrogramImage with the specified region added
     */
    public SpectrogramImage withRegion(LogSpectrogram data, SpectrogramRegion region, int hop,
                                       double sampleRate, long sampleCount, Type window, int bins,
                                       double shortScale, double longScale) {
        if (!data.isDecibels() || data.getFrameCount() == 0 || data.getBinCount() == 0)
            throw new IllegalArgumentException("Selected region contains no spectrogram data");
        BufferedImage canvas = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.drawImage(this, 0, 0, null);
        } finally {
            g.dispose();
        }
        SpectrogramImage image = new SpectrogramImage(canvas, legacyWindowFunction, startOffsetSamples,
                analysisWindow, binsPerSecond, hopSize,
                minFrequency, maxFrequency, binsPerSemitone, shortWindowScale, longWindowScale, false);
        image.logSpectrogram = logSpectrogram;
        image.displaySettings = displaySettings;
        image.renderedDisplaySettings = renderedDisplaySettings;
        image.file = file;
        image.timeExtent = sampleCount / sampleRate;
        image.sampleRate = sampleRate;
        image.patches.addAll(patches);
        Patch patch = new Patch(data, region, displaySettings.render(data), data.getTime(0), hop / sampleRate,
                window, hop, bins, shortScale, longScale, sampleRate);
        image.patches.add(patch);
        image.paintPatch(patch, patch.rendered, sampleCount / sampleRate);
        return image;
    }

    /**
     * Returns a new SpectrogramImage that retains higher-resolution regions from a previous image.
     * @param previous previous SpectrogramImage to retain regions from
     * @param duration duration of the new spectrogram in seconds
     * @return new SpectrogramImage with retained higher-resolution regions
     */
    public SpectrogramImage retainingHigherResolutionRegions(SpectrogramImage previous, double duration) {
        this.timeExtent = duration;
        if (previous == null || previous.patches.isEmpty())
            return this;
        for (Patch patch : previous.patches) {
            if (patch.hopSize > 0 && patch.binsPerSemitone > 0 && patch.hopSize <= hopSize
                    && patch.binsPerSemitone >= binsPerSemitone
                    && (patch.hopSize < hopSize || patch.binsPerSemitone > binsPerSemitone)) {
                patches.add(patch);
                paintPatch(patch, patch.rendered, duration);
            }
        }
        return this;
    }

    /**
     * setter for the sample rate of the spectrogram
     * @param sampleRate sample rate in Hz
     */
    void setSampleRate(double sampleRate) {
        this.sampleRate = sampleRate;
    }

    /**
     * returns the duration of the spectrogram in seconds, either from the time extent or from the original spectrogram data
     */
    private double duration() {
        if (timeExtent > 0)
            return timeExtent;
        if (logSpectrogram != null && logSpectrogram.getFrameCount() > 1)
            return logSpectrogram.getTime(logSpectrogram.getFrameCount() - 1)
                    + logSpectrogram.getTime(1) - logSpectrogram.getTime(0);
        throw new IllegalStateException("Original spectrogram time grid is unavailable");
    }

    /**
     * returns whether the spectrogram image has any higher-resolution regions
     * @return true if there are higher-resolution regions, false otherwise
     */
    public boolean hasRegions() {
        return !patches.isEmpty();
    }

    /**
     * renders the spectrogram image with the specified display settings, including any higher-resolution regions
     * @param settings SpectrogramDisplaySettings to be applied for rendering
     * @return new SpectrogramImage with the specified display settings applied
     */
    private BufferedImage renderLayers(SpectrogramDisplaySettings settings) {
        if (patches.isEmpty())
            return settings.render(logSpectrogram);
        BufferedImage base = settings.render(logSpectrogram);
        BufferedImage canvas = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.drawImage(base, 0, 0, getWidth(), getHeight(), null);
        } finally {
            g.dispose();
        }
        SpectrogramImage result = new SpectrogramImage(canvas, legacyWindowFunction, startOffsetSamples,
                analysisWindow, binsPerSecond, hopSize,
                minFrequency, maxFrequency, binsPerSemitone, shortWindowScale, longWindowScale, false);
        for (Patch patch : patches) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException();
            result.paintPatch(patch, patch.data == null ? patch.rendered : settings.render(patch.data), duration());
        }
        return result;
    }

    /**
     * Paints a patch of the spectrogram onto the image.
     * @param patch Patch to be painted
     * @param rendered BufferedImage representing the rendered patch
     * @param duration duration of the spectrogram in seconds
     */
    private void paintPatch(Patch patch, BufferedImage rendered, double duration) {
        Graphics2D g = createGraphics();
        try {
            drawPatch(g, patch, rendered, duration, getWidth(), getHeight());
        } finally {
            g.dispose();
        }
    }

    /** Paint native-resolution areas separately so zooming does not lose their extra detail.
     * @param graphics Graphics2D context to draw on
     * @param x x-coordinate to start drawing
     * @param width width of the drawing area
     * @param height height of the drawing area
     * @param duration duration of the spectrogram in seconds
     */
    public void drawRegions(Graphics2D graphics, double x, double width, double height, double duration) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.translate(x, 0);
            for (Patch patch : patches)
                drawPatch(g, patch, patch.rendered, duration, width, height);
        } finally {
            g.dispose();
        }
    }

    /**
     * Returns the decibel value of the visible raster cell, or null if its analysis data is unavailable.
     * @param time time in seconds relative to the start of the displayed image
     * @param frequency frequency in Hz
     * @param duration duration represented by the displayed image in seconds
     * @return the visible cell's decibel value, or null for image-only or non-decibel data
     */
    public Double getDecibelsAt(double time, double frequency, double duration) {
        if (!Double.isFinite(time) || !Double.isFinite(frequency) || !Double.isFinite(duration)
                || duration <= 0 || time < 0 || time >= duration
                || frequency < minFrequency || frequency > maxFrequency)
            return null;

        for (int i = patches.size() - 1; i >= 0; --i) {
            Patch patch = patches.get(i);
            if (!patch.region.contains(time, frequency))
                continue;
            double framePosition = (time - patch.firstTime) / patch.frameStep;
            if (framePosition < 0 || framePosition >= patch.rendered.getWidth())
                continue;
            return rasterDecibels(patch.data, framePosition / patch.rendered.getWidth(),
                    frequency, patch.region.minFrequency, patch.region.maxFrequency);
        }
        return rasterDecibels(logSpectrogram, time / duration, frequency, minFrequency, maxFrequency);
    }

    /**
     * Returns the decibel value of the raster cell at the specified normalized position and frequency.
     * @param data LogSpectrogram data to sample from
     * @param x normalized horizontal position (0.0 to 1.0)
     * @param frequency frequency in Hz
     * @param minFrequency minimum frequency in Hz for the spectrogram
     * @param maxFrequency maximum frequency in Hz for the spectrogram
     * @return decibel value at the specified position and frequency, or null if unavailable
     */
    private static Double rasterDecibels(LogSpectrogram data, double x, double frequency,
                                        double minFrequency, double maxFrequency) {
        if (data == null || !data.isDecibels() || data.getFrameCount() == 0 || data.getBinCount() == 0)
            return null;
        int frame = Math.min(data.getFrameCount() - 1, (int) (x * data.getFrameCount()));
        double y = Math.log(maxFrequency / frequency) / Math.log(maxFrequency / minFrequency);
        int row = Math.max(0, Math.min(data.getBinCount() - 1, (int) (y * data.getBinCount())));
        return (double) data.getDecibel(frame, data.getBinCount() - 1 - row);
    }

    /**
     * Draws a patch of the spectrogram onto the graphics context.
     * @param graphics Graphics2D context to draw on
     * @param patch Patch to be drawn
     * @param rendered BufferedImage representing the rendered patch
     * @param duration duration of the spectrogram in seconds
     * @param width width of the drawing area
     * @param height height of the drawing area
     */
    private void drawPatch(Graphics2D graphics, Patch patch, BufferedImage rendered, double duration,
                           double width, double height) {
        double x0 = patch.region.startTime / duration * width;
        double x1 = patch.region.endTime / duration * width;
        double logRange = Math.log(maxFrequency / minFrequency);
        double y0 = Math.log(maxFrequency / patch.region.maxFrequency) / logRange * height;
        double y1 = Math.log(maxFrequency / patch.region.minFrequency) / logRange * height;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.clip(new java.awt.geom.Rectangle2D.Double(x0, y0, x1 - x0, y1 - y0));
            AffineTransform transform = new AffineTransform();
            transform.translate(patch.firstTime / duration * width, y0);
            transform.scale(patch.frameStep / duration * width, (y1 - y0) / rendered.getHeight());
            g.drawImage(rendered, transform, null);
        } finally {
            g.dispose();
        }
    }

    /**
     * Applies the specified consumer function to each visible magnitude in the spectrogram, including higher-resolution regions.
     * @param consumer DoubleConsumer function to be applied to each visible magnitude
     */
    public void forEachVisibleMagnitude(DoubleConsumer consumer) {
        if (logSpectrogram != null)
            visitVisible(logSpectrogram, null, 0, consumer);
        for (int i = 0; i < patches.size(); ++i)
            if (patches.get(i).data != null)
                visitVisible(patches.get(i).data, patches.get(i).region, i + 1, consumer);
    }

    /**
     * Visits each visible magnitude in the specified LogSpectrogram and applies the consumer function.
     * @param data LogSpectrogram data to visit
     * @param region SpectrogramRegion defining the time and frequency range, or null for the entire spectrogram
     * @param firstOverlay index of the first overlay patch to consider for visibility
     * @param consumer DoubleConsumer function to be applied to each visible magnitude
     */
    private void visitVisible(LogSpectrogram data, SpectrogramRegion region, int firstOverlay, DoubleConsumer consumer) {
        for (int bin = 0; bin < data.getBinCount(); ++bin) {
            if (Thread.currentThread().isInterrupted())
                throw new CancellationException();
            double frequency = data.getFrequency(bin);
            for (int frame = 0; frame < data.getFrameCount(); ++frame) {
                double time = data.getTime(frame);
                if (region != null && !region.contains(time, frequency))
                    continue;
                boolean covered = false;
                for (int i = firstOverlay; i < patches.size(); ++i)
                    if (patches.get(i).region.contains(time, frequency)) {
                        covered = true;
                        break;
                    }
                if (!covered)
                    consumer.accept(data.getDecibel(frame, bin));
            }
        }
    }

    /**
     * Returns the legacy window function name used for analysis, if applicable.
     * @return legacy window function name or null if not applicable
     */
    public String getLegacyWindowFunction() {
        return legacyWindowFunction;
    }

    /**
     * Returns the start offset in samples for the analysis.
     * @return start offset in samples
     */
    public int getStartOffsetSamples() {
        return startOffsetSamples;
    }

    /**
     * Returns the minimum frequency in Hz for the spectrogram.
     * @return minimum frequency in Hz
     */
    public float getMinFrequency() {
        return this.minFrequency;
    }

    /**
     * Returns the maximum frequency in Hz for the spectrogram.
     * @return maximum frequency in Hz
     */
    public float getMaxFrequency() {
        return this.maxFrequency;
    }

    /**
     * Returns the file associated with the spectrogram image.
     * @return file associated with the spectrogram image
     */
    public File getFile() {
        return this.file;
    }

    /**
     * Sets the file associated with the spectrogram image.
     * @param file file to be associated with the spectrogram image
     */
    public void setFile(File file) {
        this.file = file;
    }

    /**
     * Returns the file for the specified region index.
     * @param index index of the region
     * @return file for the specified region index
     */
    private File regionFile(int index) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return new File(file.getParentFile(), (dot < 0 ? name : name.substring(0, dot)) + "-region-" + index + ".png");
    }

    /**
     * Returns the file for storing the spectrogram data in XML format.
     * @return file for storing the spectrogram data
     */
    private File dataFile() {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return new File(file.getParentFile(), (dot < 0 ? name : name.substring(0, dot)) + "-spectrogram.xml");
    }

    /**
     * Writes the spectrogram image and its associated data to files.
     * @throws IOException if an I/O error occurs during writing
     */
    public void writeImages() throws IOException {
        SpectrogramImage image = hasPendingDisplayRender() && logSpectrogram != null
                ? withDisplaySettings(displaySettings) : this;
        if (!ImageIO.write(image, "png", file))
            throw new IOException("No PNG writer available");
        for (int i = 0; i < image.patches.size(); ++i)
            if (!ImageIO.write(image.patches.get(i).rendered, "png", regionFile(i)))
                throw new IOException("Could not write spectrogram region image");
        if (hasStoredData())
            SpectrogramDataXml.write(dataFile(), toXml(file.toPath().toAbsolutePath().getParent()),
                    logSpectrogram, patches, timeExtent);
    }

    /**
     * Checks if the spectrogram image has any stored data, either in the main LogSpectrogram or in any of the patches.
     * @return true if there is stored data, false otherwise
     */
    private boolean hasStoredData() {
        if (logSpectrogram != null)
            return true;
        for (Patch patch : patches)
            if (patch.data != null)
                return true;
        return false;
    }

    /**
     * generate the XML data for storing the project in an .mpr file
     * @param projectPath
     * @return
     */
    public Element toXml(Path projectPath) {
        Element spectrogram = new Element("spectrogram");

        if (this.analysisWindow != null) {
            spectrogram.addAttribute(new Attribute("analysisWindow", this.analysisWindow.name()));
            spectrogram.addAttribute(new Attribute("shortWindowScale", Double.toString(this.shortWindowScale)));
            spectrogram.addAttribute(new Attribute("longWindowScale", Double.toString(this.longWindowScale)));
        } else if (this.legacyWindowFunction != null) {
            spectrogram.addAttribute(new Attribute("windowFunction", this.legacyWindowFunction));
        }
        spectrogram.addAttribute(new Attribute("hopSize", "" + this.hopSize));
        if (this.binsPerSecond > 0)
            spectrogram.addAttribute(new Attribute("binsPerSecond", Integer.toString(this.binsPerSecond)));
        if (this.sampleRate > 0)
            spectrogram.addAttribute(new Attribute("sampleRate", Double.toString(this.sampleRate)));
        spectrogram.addAttribute(new Attribute("minFrequency", "" + this.minFrequency));
        spectrogram.addAttribute(new Attribute("maxFrequency", "" + this.maxFrequency));
        spectrogram.addAttribute(new Attribute("binsPerSemitone", "" + this.binsPerSemitone));
        spectrogram.addAttribute(new Attribute("normalize", "" + this.normalize));
        spectrogram.addAttribute(new Attribute("palette", this.displaySettings.palette.name()));
        spectrogram.addAttribute(new Attribute("lowestDecibel", Float.toString(this.displaySettings.lowestDecibel)));
        spectrogram.addAttribute(new Attribute("highestDecibel", Float.toString(this.displaySettings.highestDecibel)));
        spectrogram.addAttribute(new Attribute("midRemap", Float.toString(this.displaySettings.midRemap)));
        spectrogram.addAttribute(new Attribute("file", projectPath.relativize(this.file.toPath()).toString()));
        if (hasStoredData())
            spectrogram.addAttribute(new Attribute("dataFile", projectPath.relativize(dataFile().toPath()).toString()));
        for (int i = 0; i < patches.size(); ++i) {
            Patch patch = patches.get(i);
            Element area = new Element("region");
            area.addAttribute(new Attribute("file", projectPath.relativize(regionFile(i).toPath()).toString()));
            area.addAttribute(new Attribute("startTime", Double.toString(patch.region.startTime)));
            area.addAttribute(new Attribute("endTime", Double.toString(patch.region.endTime)));
            area.addAttribute(new Attribute("minFrequency", Double.toString(patch.region.minFrequency)));
            area.addAttribute(new Attribute("maxFrequency", Double.toString(patch.region.maxFrequency)));
            area.addAttribute(new Attribute("firstTime", Double.toString(patch.firstTime)));
            area.addAttribute(new Attribute("frameStep", Double.toString(patch.frameStep)));
            spectrogram.appendChild(area);
        }

        return spectrogram;
    }

    /**
     * factory to create SpectrogramImage from the corresponding entry in an .mpr file
     * @param projectAudioData element containing the spectrogram data
     * @param projectBasePath base path of the project
     * @return created SpectrogramImage or null if creation fails
     */
    protected static SpectrogramImage createSpectrogramImage(Element projectAudioData, String projectBasePath) {
        Element spectrogramData = projectAudioData.getFirstChildElement("spectrogram");
        if (spectrogramData == null)
            return null;

        String dataFile = spectrogramData.getAttributeValue("dataFile");
        if (dataFile != null) {
            try {
                return SpectrogramDataXml.read(new File(Tools.uniformPath(projectBasePath + dataFile)),
                        new File(Tools.uniformPath(projectBasePath + spectrogramData.getAttributeValue("file"))),
                        spectrogramData);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException("Could not load spectrogram data: " + dataFile, e);
            }
        }

        File imageFile = new File(Tools.uniformPath(projectBasePath + spectrogramData.getAttributeValue("file")));
        if (!imageFile.exists())
            return null;

        BufferedImage image = null;
        try {
            image = ImageIO.read(imageFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
        if (image == null) {
            System.out.println("DEBUG");
            return null;
        }

        int hopSize = Integer.parseInt(spectrogramData.getAttributeValue("hopSize"));
        float minFrequency = Float.parseFloat(spectrogramData.getAttributeValue("minFrequency"));
        float maxFrequency = Float.parseFloat(spectrogramData.getAttributeValue("maxFrequency"));
        int binsPerSemitone = Integer.parseInt(spectrogramData.getAttributeValue("binsPerSemitone"));
        boolean normalize = Boolean.parseBoolean(spectrogramData.getAttributeValue("normalize"));

        String analysisWindow = spectrogramData.getAttributeValue("analysisWindow");
        if (analysisWindow != null) {
            SpectrogramImage specImg = new SpectrogramImage(image, null, 0,
                    Type.valueOf(analysisWindow), storedBinsPerSecond(spectrogramData), hopSize,
                    minFrequency, maxFrequency,
                    binsPerSemitone, Double.parseDouble(spectrogramData.getAttributeValue("shortWindowScale")),
                    Double.parseDouble(spectrogramData.getAttributeValue("longWindowScale")), normalize);
            specImg.setFile(imageFile);
            specImg.loadRegions(spectrogramData, projectBasePath);
            specImg.displaySettings = displaySettingsFromXml(spectrogramData);
            specImg.renderedDisplaySettings = specImg.displaySettings;
            return specImg;
        }

        String windowFunctionString = spectrogramData.getAttributeValue("windowFunction");
        SpectrogramImage specImg = new SpectrogramImage(image, windowFunctionString,
                legacyStartOffset(windowFunctionString), null, storedBinsPerSecond(spectrogramData),
                hopSize, minFrequency, maxFrequency,
                binsPerSemitone, Double.NaN, Double.NaN, normalize);
        specImg.setFile(imageFile);
        specImg.loadRegions(spectrogramData, projectBasePath);
        specImg.displaySettings = displaySettingsFromXml(spectrogramData);
        specImg.renderedDisplaySettings = specImg.displaySettings;
        return specImg;
    }

    /**
     * Retrieves the number of bins per second from the metadata element.
     * @param metadata Element containing the spectrogram metadata
     * @return number of bins per second, or 0 if not specified
     */
    private static int storedBinsPerSecond(Element metadata) {
        String value = metadata.getAttributeValue("binsPerSecond");
        return value == null ? 0 : Integer.parseInt(value);
    }

    /**
     * Extracts the legacy start offset from the window function string.
     * @param windowFunction String representation of the window function
     * @return start offset in samples, or 0 if not specified or invalid
     */
    private static int legacyStartOffset(String windowFunction) {
        if (windowFunction == null)
            return 0;
        int equals = windowFunction.lastIndexOf('=');
        int end = windowFunction.indexOf('}', equals + 1);
        if (equals < 0 || end < 0)
            return 0;
        try {
            int length = Integer.parseInt(windowFunction.substring(equals + 1, end));
            return length > 0 ? length / 2 : 0;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * Creates SpectrogramDisplaySettings from the metadata element.
     * @param metadata Element containing the spectrogram metadata
     * @return SpectrogramDisplaySettings created from the metadata
     */
    private static SpectrogramDisplaySettings displaySettingsFromXml(Element metadata) {
        if (metadata.getAttribute("palette") == null)
            return SpectrogramDisplaySettings.defaults();
        return new SpectrogramDisplaySettings(
                SpectrogramDisplaySettings.Palette.valueOf(metadata.getAttributeValue("palette")),
                Float.parseFloat(metadata.getAttributeValue("lowestDecibel")),
                Float.parseFloat(metadata.getAttributeValue("highestDecibel")),
                Float.parseFloat(metadata.getAttributeValue("midRemap")));
    }

    /**
     * Loads higher-resolution regions from the metadata element and adds them to the spectrogram image.
     * @param settings Element containing the spectrogram region metadata
     * @param projectBasePath base path of the project
     */
    private void loadRegions(Element settings, String projectBasePath) {
        nu.xom.Elements areas = settings.getChildElements("region");
        for (int i = 0; i < areas.size(); ++i) {
            Element area = areas.get(i);
            File imageFile = new File(Tools.uniformPath(projectBasePath + area.getAttributeValue("file")));
            try {
                BufferedImage rendered = ImageIO.read(imageFile);
                if (rendered == null)
                    throw new IOException("Unsupported spectrogram region image: " + imageFile);
                SpectrogramRegion region = new SpectrogramRegion(
                        Double.parseDouble(area.getAttributeValue("startTime")),
                        Double.parseDouble(area.getAttributeValue("endTime")),
                        Double.parseDouble(area.getAttributeValue("minFrequency")),
                        Double.parseDouble(area.getAttributeValue("maxFrequency")));
                patches.add(new Patch(null, region, rendered,
                        Double.parseDouble(area.getAttributeValue("firstTime")),
                        Double.parseDouble(area.getAttributeValue("frameStep")), null, 0, 0,
                        Double.NaN, Double.NaN, Double.NaN));
            } catch (IOException e) {
                // The composite PNG still contains this area at the original display resolution.
                e.printStackTrace();
            }
        }
    }

    /**
     * Creates a SpectrogramImage from stored metadata, LogSpectrogram data, and associated files.
     * @param metadata Element containing the spectrogram metadata
     * @param data LogSpectrogram data for the spectrogram
     * @param imageFile File representing the main spectrogram image
     * @param patches ArrayList of Patch objects representing higher-resolution regions
     * @param timeExtent duration of the spectrogram in seconds
     * @return created SpectrogramImage
     */
    static SpectrogramImage fromStored(Element metadata, LogSpectrogram data, File imageFile,
                                       ArrayList<Patch> patches, double timeExtent) {
        if (data == null) {
            Element audio = new Element("audio");
            Element imageMetadata = (Element) metadata.copy();
            if (imageMetadata.getAttribute("dataFile") != null)
                imageMetadata.removeAttribute(imageMetadata.getAttribute("dataFile"));
            audio.appendChild(imageMetadata);
            SpectrogramImage image = createSpectrogramImage(audio, imageFile.getAbsoluteFile().getParent() + File.separator);
            if (image == null)
                throw new IllegalArgumentException("Legacy spectrogram image is missing: " + imageFile);
            image.timeExtent = timeExtent;
            for (Patch patch : patches)
                image.patches.add(new Patch(patch.data, patch.region,
                        patch.data == null ? patch.rendered : image.displaySettings.render(patch.data),
                        patch.firstTime, patch.frameStep, patch.window, patch.hopSize, patch.binsPerSemitone,
                        patch.shortWindowScale, patch.longWindowScale, patch.sampleRate));
            return image;
        }
        SpectrogramImage image = new SpectrogramImage(data,
                Type.valueOf(metadata.getAttributeValue("analysisWindow")),
                storedBinsPerSecond(metadata),
                Integer.parseInt(metadata.getAttributeValue("hopSize")),
                Float.parseFloat(metadata.getAttributeValue("minFrequency")),
                Float.parseFloat(metadata.getAttributeValue("maxFrequency")),
                Integer.parseInt(metadata.getAttributeValue("binsPerSemitone")),
                Double.parseDouble(metadata.getAttributeValue("shortWindowScale")),
                Double.parseDouble(metadata.getAttributeValue("longWindowScale")),
                Boolean.parseBoolean(metadata.getAttributeValue("normalize")));
        image.file = imageFile;
        image.timeExtent = timeExtent;
        if (metadata.getAttributeValue("sampleRate") != null)
            image.sampleRate = Double.parseDouble(metadata.getAttributeValue("sampleRate"));
        image.patches.addAll(patches);
        SpectrogramDisplaySettings settings = displaySettingsFromXml(metadata);
        return image.withDisplaySettings(settings);
    }
}
