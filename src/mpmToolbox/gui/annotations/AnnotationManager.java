package mpmToolbox.gui.annotations;

import meico.mei.Helper;
import mpmToolbox.gui.ProjectPane;
import mpmToolbox.gui.Settings;
import mpmToolbox.projectData.SvgData;
import mpmToolbox.projectData.annotations.AnnotationData;
import mpmToolbox.projectData.annotations.AnnotationLink;
import mpmToolbox.projectData.annotations.AnnotationPlacement;
import mpmToolbox.projectData.score.Score;
import mpmToolbox.projectData.score.ScoreNode;
import mpmToolbox.projectData.score.ScorePage;
import mpmToolbox.projectData.annotations.MeiAnnotationConverter;
import nu.xom.Attribute;
import nu.xom.Element;
import nu.xom.Elements;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Manages the project's annotations: the data (add, remove, create), the visibility of the overlays,
 * the hover/selection state that is shared by all tabs, and the overlay panels that render each placement.
 * Views (tabs, overlay layers, the annotation tree) only register as listeners and display what is managed here.
 * @author Lars Engeln
 */
public class AnnotationManager {
    private static final double DEFAULT_SCORE_WIDTH = 0.3;      // relative to the page image size
    private static final double DEFAULT_SCORE_HEIGHT = 0.15;
    private static final double DEFAULT_RELATIVE_WIDTH = 0.3;
    private static final double DEFAULT_RELATIVE_HEIGHT = 0.2;
    private static final Color ANNOTATION_CONNECTION_COLOR = new Color(255, 210, 0);

    private final ProjectPane projectPane;
    private final CopyOnWriteArrayList<Runnable> changeListeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Runnable> activeListeners = new CopyOnWriteArrayList<>();
    private final IdentityHashMap<AnnotationOverlayLayer, OverlayLayerState> overlayLayers = new IdentityHashMap<>();
    private AnnotationData hoveredAnnotation = null;
    private AnnotationData selectedAnnotation = null;
    private AnnotationData linkingAnnotation = null;
    private AnnotationLink hoveredLink = null;
    private boolean overlayZoomEnabled = true;

    /**
     * Holds the state of an overlay layer, including its filter, visibility condition, content area,
     * projection, link resolver, pane ID, and placement initializer.
     * @author Lars Engeln
     */
    private static class OverlayLayerState {
        private final AnnotationPlacement.TabType tabType;
        private final IdentityHashMap<AnnotationPlacement, AnnotationOverlayPanel> overlayPanels = new IdentityHashMap<>();
        private Predicate<AnnotationPlacement> filter = placement -> true;
        private BooleanSupplier visibleWhen = () -> true;
        private Supplier<Rectangle> contentArea = () -> new Rectangle();
        private AnnotationOverlayLayer.Projection projection;
        private Function<MouseEvent, AnnotationLink> linkResolver = event -> null;
        private String paneId = null;
        private Consumer<AnnotationPlacement> placementInitializer = placement -> {};
        private OverlayLayerState(AnnotationPlacement.TabType tabType) {
            this.tabType = tabType;
        }
    }

    /**
     * Creates an AnnotationManager for the given ProjectPane, which manages the annotations and their overlays.
     * @param projectPane the ProjectPane that contains the annotations
     */
    public AnnotationManager(ProjectPane projectPane) {
        this.projectPane = projectPane;
        java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(event -> {
            if (this.isLinking() && (event.getID() == java.awt.event.KeyEvent.KEY_PRESSED) && (event.getKeyCode() == java.awt.event.KeyEvent.VK_ESCAPE)) {
                this.cancelLinking();
                return true;
            }
            return false;
        });
    }

    /**
     * Adds a listener that is called whenever annotation data or the overlay visibility changed.
     * @param listener is called whenever annotation data or the overlay visibility changed
     */
    public void addChangeListener(Runnable listener) {
        this.changeListeners.add(listener);
    }

    /**
     * Adds a listener that is called whenever the hovered or the selected annotation changed.
     * @param listener is called whenever the hovered or the selected annotation changed
     */
    public void addActiveListener(Runnable listener) {
        this.activeListeners.add(listener);
    }

    /**
     * Notifies all registered change listeners that the annotation data or overlay visibility has changed.
     */
    public void notifyChanged() {
        for (Runnable listener : this.changeListeners) {
            listener.run();
        }
    }

    /**
     * Notifies all registered active listeners that the hovered or selected annotation has changed.
     */
    private void notifyActiveChanged() {
        for (Runnable listener : this.activeListeners) {
            listener.run();
        }
    }

    // ---- persistence (called by ProjectData) ----

    /**
     * Read the annotations of an MPR via the MeiAnnotationConverter.
     * @param mprRoot root element of the MPR xml
     * @param target list to which the loaded annotations are added
     * @param msmRoot root of the MSM (for resolving #id references)
     * @param mpmRoot root of the MPM or null
     * @param score the score, needed to restore the score placement positions in image pixels
     * @param pathResolver converts a project-relative path into an absolute one
     * @return the stored overlay visibility or null if it is not stored
     */
    public static Boolean load(Element mprRoot, java.util.List<AnnotationData> target, Element msmRoot, Element mpmRoot, Score score, UnaryOperator<String> pathResolver) {
        Boolean visible = null;

        Element meiElt = mprRoot.getFirstChildElement("annotations");
        if (meiElt != null) {
            String v = meiElt.getAttributeValue("visible");
            if (v != null) {
                visible = Boolean.parseBoolean(v);
            }
            try {
                mapScorePageTargets(meiElt, pathResolver);
                Set<String> msmIds = collectIds(msmRoot);
                Set<String> mpmIds = (mpmRoot == null) ? null : collectIds(mpmRoot);
                java.util.List<AnnotationData> loaded = MeiAnnotationConverter.fromXML(meiElt, msmIds::contains, (mpmIds == null) ? null : mpmIds::contains);
                scaleScorePositions(loaded, score, true);
                target.addAll(loaded);
            } catch (IllegalArgumentException ex) {
                ex.printStackTrace();
            }
        }

        return visible;
    }

    /**
     * Write the annotations as MEI section into the MPR xml.
     * @param mprRoot root element of the MPR xml
     * @param annotations the annotations
     * @param overlayVisible overlay visibility flag
     * @param score the score, needed to normalize the score placement positions
     * @param pathRelativizer converts an absolute path into a project-relative one
     */
    public static void save(Element mprRoot, java.util.List<AnnotationData> annotations, boolean overlayVisible, Score score, UnaryOperator<String> pathRelativizer) {
        if (annotations.isEmpty() && overlayVisible) {
            return;
        }
        Element annotationsElt;
        scaleScorePositions(annotations, score, false);
        try {
            annotationsElt = MeiAnnotationConverter.toXML(annotations);
        } finally {
            scaleScorePositions(annotations, score, true);
        }
        mapScorePageTargets(annotationsElt, pathRelativizer);
        annotationsElt.addAttribute(new Attribute("visible", Boolean.toString(overlayVisible)));
        mprRoot.appendChild(annotationsElt);
    }

    /**
     * The x and y of score placements are image pixels in the application, but the MEI zones need relative coordinates.
     * @param annotations annotations to scale
     * @param score score, needed to normalize the score placement positions
     * @param toPixels true to convert relative to pixels, false for pixels to relative
     */
    private static void scaleScorePositions(java.util.List<AnnotationData> annotations, Score score, boolean toPixels) {
        Map<String, ScorePage> pages = new java.util.HashMap<>();
        for (ScorePage page : score.getAllPages()) {
            pages.put(page.getFile().getAbsolutePath(), page);
        }
        for (AnnotationData annotation : annotations) {
            long updatedAt = annotation.getUpdatedAt();
            for (AnnotationPlacement placement : annotation.getPlacements()) {
                ScorePage page = pages.get(placement.getSource());
                if ((placement.getTabType() != AnnotationPlacement.TabType.SCORE) || (page == null)) {
                    continue;
                }
                double w = page.getImage().getWidth();
                double h = page.getImage().getHeight();
                placement.setX(toPixels ? placement.getX() * w : placement.getX() / w);
                placement.setY(toPixels ? placement.getY() * h : placement.getY() / h);
            }
            annotation.setUpdatedAt(updatedAt);
        }
    }

    /**
     * Apply a path mapping to the score page references (surface graphics and placement pages) of an annotations element.
     * @param annotationsElt annotations element
     * @param mapping a function to apply to each path
     */
    private static void mapScorePageTargets(Element annotationsElt, UnaryOperator<String> mapping) {
        Element score = annotationsElt.getFirstChildElement("score", MeiAnnotationConverter.MEI_NS);
        if (score != null) {
            Elements recordings = score.getChildElements("recording", MeiAnnotationConverter.MEI_NS);
            for (int i = 0; i < recordings.size(); ++i) {
                Elements avFiles = recordings.get(i).getChildElements("avFile", MeiAnnotationConverter.MEI_NS);
                for (int j = 0; j < avFiles.size(); ++j) {
                    mapAttribute(avFiles.get(j).getAttribute("target"), mapping);
                }
            }
            Elements facsimiles = score.getChildElements("facsimile", MeiAnnotationConverter.MEI_NS);
            for (int i = 0; i < facsimiles.size(); ++i) {
                Elements surfaces = facsimiles.get(i).getChildElements("surface", MeiAnnotationConverter.MEI_NS);
                for (int j = 0; j < surfaces.size(); ++j) {
                    Elements graphics = surfaces.get(j).getChildElements("graphic", MeiAnnotationConverter.MEI_NS);
                    for (int k = 0; k < graphics.size(); ++k) {
                        mapAttribute(graphics.get(k).getAttribute("target"), mapping);
                    }
                }
            }
        }
        Elements placements = annotationsElt.getChildElements("placement");
        for (int i = 0; i < placements.size(); ++i) {
            mapAttribute(placements.get(i).getAttribute("source"), mapping);
        }
    }

    /**
     * Maps an attribute's value using the provided mapping function, if the attribute is not null and has a non-empty value.
     * @param attribute the attribute to map
     * @param mapping a function to apply to the attribute's value
     */
    private static void mapAttribute(Attribute attribute, UnaryOperator<String> mapping) {
        if ((attribute != null) && !attribute.getValue().isEmpty()) {
            attribute.setValue(mapping.apply(attribute.getValue()));
        }
    }

    /**
     * collects all XML IDs in the subtree of the given root element
     * @param root root element to process
     */
    private static Set<String> collectIds(Element root) {
        Set<String> ids = new HashSet<>();
        collectIds(root, ids);
        return ids;
    }

    /**
     * collects XML IDs from the given element and its descendants, adding them to the provided set.
     * @param element current element to process
     * @param ids set to collect IDs into
     */
    private static void collectIds(Element element, Set<String> ids) {
        String id = Helper.getAttributeValue("id", element);
        if (id != null) {
            ids.add(id);
        }
        Elements children = element.getChildElements();
        for (int i = 0; i < children.size(); ++i) {
            collectIds(children.get(i), ids);
        }
    }

    // ---- data ----

    /**
     * Returns the list of annotations managed by this AnnotationManager.
     * @return list of annotations
     */
    public ArrayList<AnnotationData> getAnnotations() {
        return this.projectPane.getProjectData().getAnnotations();
    }

    /**
     * Adds an annotation to the project data.
     * @param annotation the annotation to add
     * @return true if the annotation was added, false otherwise
     */
    public boolean add(AnnotationData annotation) {
        boolean added = this.projectPane.getProjectData().addAnnotation(annotation);
        if (added) {
            this.notifyChanged();
        }
        return added;
    }

    /**
     * Removes an annotation from the project data.
     * @param annotation the annotation to remove
     * @return true if the annotation was removed, false otherwise
     */
    public boolean remove(AnnotationData annotation) {
        boolean removed = this.projectPane.getProjectData().removeAnnotation(annotation);
        if (removed) {
            for (AnnotationData other : this.getAnnotations()) {
                other.getLinks().removeIf(link -> (link.getType() == AnnotationLink.LinkType.ANNOTATION) && link.getTarget().equals(annotation.getId()));
            }
            if (this.hoveredLink != null && this.hoveredLink.getType() == AnnotationLink.LinkType.ANNOTATION && this.hoveredLink.getTarget().equals(annotation.getId())) {
                this.hoveredLink = null;
            }
            if (this.hoveredAnnotation == annotation) {
                this.hoveredAnnotation = null;
            }
            if (this.selectedAnnotation == annotation) {
                this.selectedAnnotation = null;
            }
            this.notifyChanged();
            this.notifyActiveChanged();
        }
        return removed;
    }

    /**
     * @return true if the annotation overlay is visible, false otherwise
     */
    public boolean isOverlayVisible() {
        return this.projectPane.getProjectData().isAnnotationOverlayVisible();
    }

    /**
     * Sets the visibility of the annotation overlay.
     * @param visible true to make the overlay visible, false to hide it
     */
    public void setOverlayVisible(boolean visible) {
        this.projectPane.getProjectData().setAnnotationOverlayVisible(visible);
        this.notifyChanged();
    }

    /**
     * Returns whether overlays that live in zoomable views (the score) are scaled together with the zoom.
     * @return true if overlays that live in zoomable views (the score) are scaled together with the zoom; otherwise they keep their screen size
     */
    public boolean isOverlayZoomEnabled() {
        return this.overlayZoomEnabled;
    }

    /**
     * Sets whether overlays that live in zoomable views (the score) are scaled together with the zoom.
     * @param enabled true to scale overlays with zoom, false to keep their screen size
     */
    public void setOverlayZoomEnabled(boolean enabled) {
        this.overlayZoomEnabled = enabled;
        this.notifyChanged();
    }

    // ---- overlay layers ----

    /**
     * Registers an overlay layer with the given tab type, initializing its state and projection.
     * @param layer overlay layer to register
     * @param tabType tab type associated with the overlay layer
     */
    public void registerOverlayLayer(AnnotationOverlayLayer layer, AnnotationPlacement.TabType tabType) {
        OverlayLayerState state = new OverlayLayerState(tabType);
        state.contentArea = () -> new Rectangle(0, 0, Math.max(1, layer.getWidth()), Math.max(1, layer.getHeight()));
        state.projection = this.createDefaultProjection(state);
        this.overlayLayers.put(layer, state);
    }

    /**
     * Sets the filter for the overlay layer.
     * @param layer overlay layer
     * @param filter filter to apply
     */
    public void setOverlayFilter(AnnotationOverlayLayer layer, Predicate<AnnotationPlacement> filter) {
        this.getOverlayLayerState(layer).filter = (filter != null) ? filter : placement -> true;
    }

    /**
     * Sets the condition under which the overlay layer is visible.
     * @param layer overlay layer
     * @param visibleWhen condition to determine visibility
     */
    public void setOverlayVisibleWhen(AnnotationOverlayLayer layer, BooleanSupplier visibleWhen) {
        this.getOverlayLayerState(layer).visibleWhen = (visibleWhen != null) ? visibleWhen : () -> true;
    }

    /**
     * Sets the content area for the overlay layer.
     * @param layer overlay layer
     * @param contentArea supplier for the content area
     */
    public void setOverlayContentArea(AnnotationOverlayLayer layer, Supplier<Rectangle> contentArea) {
        OverlayLayerState state = this.getOverlayLayerState(layer);
        state.contentArea = (contentArea != null) ? contentArea : () -> new Rectangle(0, 0, Math.max(1, layer.getWidth()), Math.max(1, layer.getHeight()));
        if (state.projection == null) {
            state.projection = this.createDefaultProjection(state);
        }
    }

    /**
     * Sets the projection for the overlay layer.
     * @param layer overlay layer
     * @param projection projection to set
     */
    public void setOverlayProjection(AnnotationOverlayLayer layer, AnnotationOverlayLayer.Projection projection) {
        OverlayLayerState state = this.getOverlayLayerState(layer);
        state.projection = (projection != null) ? projection : this.createDefaultProjection(state);
    }

    /**
     * Sets the link resolver for the overlay layer.
     * @param layer overlay layer
     * @param linkResolver function to resolve links from mouse events
     */
    public void setOverlayLinkResolver(AnnotationOverlayLayer layer, Function<MouseEvent, AnnotationLink> linkResolver) {
        this.getOverlayLayerState(layer).linkResolver = (linkResolver != null) ? linkResolver : event -> null;
    }

    /**
     * Sets the pane ID for the overlay layer.
     * @param layer overlay layer
     * @param paneId the id of the pane that the layer represents; only placements of this pane (or without a pane) are shown there; null for tabs without distinct panes
     */
    public void setOverlayPaneId(AnnotationOverlayLayer layer, String paneId) {
        this.getOverlayLayerState(layer).paneId = paneId;
    }

    /**
     * Sets the initializer for the overlay layer's placements.
     * @param layer overlay layer
     * @param initializer completes a newly created placement with the tab specific data (e.g. the page or audio file) before it is positioned
     */
    public void setOverlayPlacementInitializer(AnnotationOverlayLayer layer, Consumer<AnnotationPlacement> initializer) {
        this.getOverlayLayerState(layer).placementInitializer = (initializer != null) ? initializer : placement -> {};
    }

    /**
     * Returns whether the given placement is shown in the overlay layer's tab and pane.
     * @param state overlay layer state
     * @param placement placement to check
     * @return true if the placement is shown in the overlay layer's tab and pane; otherwise false
     */
    private boolean isShownIn(OverlayLayerState state, AnnotationPlacement placement) {
        if (placement.getTabType() != state.tabType) {
            return false;
        }
        if ((state.paneId != null) && !placement.getPane().isEmpty() && !placement.getPane().equals(state.paneId)) {
            return false;
        }
        return state.filter.test(placement);
    }

    /**
     * Drop an annotation into the pane of the given layer. An existing placement in that pane is moved to the drop position.
     * @param layer overlay layer into which the annotation is dropped
     * @param annotation annotation to drop
     * @param point drop position in the coordinates of the layer
     * @return true if the drop was accepted
     */
    public boolean dropAnnotation(AnnotationOverlayLayer layer, AnnotationData annotation, Point point) {
        OverlayLayerState state = this.getOverlayLayerState(layer);
        if ((annotation == null) || !this.getAnnotations().contains(annotation) || !this.canDropInto(layer)) {
            return false;
        }
        for (AnnotationPlacement placement : annotation.getPlacements()) {
            if (this.isShownIn(state, placement)) {
                state.projection.moveTo(placement, point);
                this.notifyChanged();
                this.setSelected(annotation);
                return true;
            }
        }

        boolean score = state.tabType == AnnotationPlacement.TabType.SCORE;
        AnnotationPlacement placement = new AnnotationPlacement(state.tabType, 0.0, 0.0, score ? DEFAULT_SCORE_WIDTH : DEFAULT_RELATIVE_WIDTH, score ? DEFAULT_SCORE_HEIGHT : DEFAULT_RELATIVE_HEIGHT, "");
        placement.setPane((state.paneId == null) ? "" : state.paneId);
        state.placementInitializer.accept(placement);
        state.projection.moveTo(placement, point);
        if (!state.filter.test(placement)) {
            return false;
        }
        annotation.addPlacement(placement);
        this.notifyChanged();
        this.setSelected(annotation);
        return true;
    }

    /**
     * Returns whether an annotation can be dropped into the given overlay layer.
     * @param layer overlay layer to check
     * @return true if an annotation can be dropped into the overlay layer; otherwise false
     */
    public boolean canDropInto(AnnotationOverlayLayer layer) {
        return this.getOverlayLayerState(layer).visibleWhen.getAsBoolean();
    }

    /**
     * Returns the overlay panel for the given layer and placement, or null if it does not exist.
     * @param layer overlay layer
     * @param placement placement for which to get the overlay panel
     * @return the overlay panel for the given layer and placement, or null if it does not exist
     */
    public AnnotationOverlayPanel getOverlayPanel(AnnotationOverlayLayer layer, AnnotationPlacement placement) {
        OverlayLayerState state = this.overlayLayers.get(layer);
        return (state != null) ? state.overlayPanels.get(placement) : null;
    }

    /**
     * Synchronizes the overlay layer with the current annotations, updating or creating overlay panels as needed.
     * @param layer overlay layer to synchronize
     */
    public void syncOverlayLayer(AnnotationOverlayLayer layer) {
        OverlayLayerState state = this.getOverlayLayerState(layer);
        if (!this.isOverlayVisible() || !state.visibleWhen.getAsBoolean()) {
            if (!state.overlayPanels.isEmpty()) {
                layer.removeAll();
                state.overlayPanels.clear();
                layer.revalidate();
                layer.repaint();
            }
            return;
        }

        double contentScale = state.projection.contentScale();
        FontMetrics metrics = layer.getOwner().getFontMetrics(AnnotationOverlayPanel.deriveOverlayFont(layer.getOwner().getFont(), contentScale));
        ArrayList<AnnotationPlacement> shown = new ArrayList<>();

        // Update or create overlay panels for annotations that should be shown in this layer
        for (AnnotationData annotation : new ArrayList<>(this.getAnnotations())) {
            for (AnnotationPlacement placement : annotation.getPlacements()) {
                if (!this.isShownIn(state, placement)) {
                    continue;
                }
                shown.add(placement);

                AnnotationOverlayPanel overlayPanel = state.overlayPanels.get(placement);
                if (overlayPanel == null) {
                    overlayPanel = new AnnotationOverlayPanel(layer, annotation, placement);
                    state.overlayPanels.put(placement, overlayPanel);
                    layer.add(overlayPanel);
                } else {
                    overlayPanel.updateAnnotation(annotation, placement);
                }

                AnnotationOverlayLayer.Projection projection = state.projection;
                overlayPanel.setUnitToPixel(projection.xUnitToPixel(), projection.yUnitToPixel());
                overlayPanel.setContentScale(contentScale);
                Point anchor = projection.anchor(placement);
                Rectangle bounds = AnnotationOverlayPanel.computeOverlayBounds(
                        annotation, placement, metrics, anchor.x, anchor.y,
                        projection.xUnitToPixel(), projection.yUnitToPixel(), contentScale);
                if (overlayPanel.setOverlayBounds(bounds)) {
                    overlayPanel.validate();
                }
            }
        }

        ArrayList<AnnotationPlacement> stale = new ArrayList<>();
        // Remove overlay panels for placements that are no longer shown in this layer
        for (Map.Entry<AnnotationPlacement, AnnotationOverlayPanel> entry : state.overlayPanels.entrySet()) {
            if (!shown.contains(entry.getKey())) {
                layer.remove(entry.getValue());
                stale.add(entry.getKey());
            }
        }
        for (AnnotationPlacement placement : stale) {
            state.overlayPanels.remove(placement);
        }
        layer.revalidate();
    }

    /**
     * Moves the overlay placement to a new anchor point in the overlay layer.
     * @param layer overlay layer containing the placement
     * @param placement placement to move
     * @param anchor new anchor point in the overlay layer's coordinate system
     */
    public void moveOverlayPlacement(AnnotationOverlayLayer layer, AnnotationPlacement placement, Point anchor) {
        this.getOverlayLayerState(layer).projection.moveTo(placement, anchor);
    }

    /**
     * Resolves the link associated with a mouse event in the overlay layer.
     * @param layer overlay layer where the event occurred
     * @param event mouse event to resolve
     * @return the resolved AnnotationLink, or null if none is found
     */
    public AnnotationLink resolveOverlayLink(AnnotationOverlayLayer layer, MouseEvent event) {
        return this.getOverlayLayerState(layer).linkResolver.apply(event);
    }

    // ---- creation ----

    /**
     * Creates a new annotation with a placement in the specified tab at the given coordinates and page path.
     * @param tab tab type where the annotation is placed
     * @param x x-coordinate of the placement
     * @param y y-coordinate of the placement
     * @param pagePath path to the page associated with the placement
     * @return the created AnnotationData, or null if creation failed
     */
    public AnnotationData create(AnnotationPlacement.TabType tab, double x, double y, String pagePath) {
        return this.create(tab, x, y, pagePath, "");
    }

    /**
     * Creates a new annotation with a placement in the specified tab at the given coordinates, page path, and pane.
     * @param tab tab type where the annotation is placed
     * @param x x-coordinate of the placement
     * @param y y-coordinate of the placement
     * @param pagePath path to the page associated with the placement
     * @param pane the pane of the tab in which the annotation is shown, empty for all panes
     * @return the created AnnotationData, or null if creation failed
     */
    public AnnotationData create(AnnotationPlacement.TabType tab, double x, double y, String pagePath, String pane) {
        AnnotationData annotation = new AnnotationData("");
        AnnotationPlacement placement;
        if (tab == AnnotationPlacement.TabType.SCORE) {
            placement = new AnnotationPlacement(tab, x, y, DEFAULT_SCORE_WIDTH, DEFAULT_SCORE_HEIGHT, pagePath);
        } else {
            placement = new AnnotationPlacement(tab, x, y, DEFAULT_RELATIVE_WIDTH, DEFAULT_RELATIVE_HEIGHT, (tab == AnnotationPlacement.TabType.AUDIO) ? pagePath : "");
        }
        placement.setPane(pane);
        annotation.addPlacement(placement);
        return this.add(annotation) ? annotation : null;
    }

    /**
     * Creates a new annotation with a placement in the specified tab at the given coordinates, with an empty page path.
     * @param tab tab type where the annotation is placed
     * @param x x-coordinate of the placement
     * @param y y-coordinate of the placement
     * @return the created AnnotationData, or null if creation failed
     */
    public AnnotationData create(AnnotationPlacement.TabType tab, double x, double y) {
        return this.create(tab, x, y, "");
    }

    // ---- linking ----

    /**
     * Starts the linking process for the given annotation, setting it as the currently linking annotation.
     * @param annotation the annotation to start linking from
     */
    public void startLinking(AnnotationData annotation) {
        this.linkingAnnotation = annotation;
        this.notifyChanged();
    }

    /**
     * Returns the annotation that is currently being linked, or null if no linking is in progress.
     * @return the annotation that is currently being linked, or null if no linking is in progress
     */
    public AnnotationData getLinkingAnnotation() {
        return this.linkingAnnotation;
    }

    /**
     * Cancels the linking process, clearing the currently linking annotation.
     */
    public void cancelLinking() {
        if (this.linkingAnnotation != null) {
            this.linkingAnnotation = null;
            this.notifyChanged();
        }
    }

    /**
     * Returns whether an annotation is currently being linked.
     * @return true if an annotation is currently being linked, false otherwise
     */
    public boolean isLinking() {
        return this.linkingAnnotation != null;
    }

    /**
     * Finishes the linking process for the currently linking annotation by adding the given link.
     * @param link the link to add to the currently linking annotation
     */
    public void finishLinking(AnnotationLink link) {
        if ((this.linkingAnnotation == null) || (link == null)) {
            return;
        }
        this.linkingAnnotation.addLink(link);
        this.linkingAnnotation = null;
        this.notifyChanged();
    }

    // ---- hover and selection ----

    /**
     * Returns the annotation that is currently hovered over, or null if none.
     * @return the annotation that is currently hovered over, or null if none
     */
    public AnnotationData getHovered() {
        return this.hoveredAnnotation;
    }

    /**
     * Returns the annotation that is currently selected, or null if none.
     * @return the annotation that is currently selected, or null if none
     */
    public AnnotationData getSelected() {
        return this.selectedAnnotation;
    }

    /**
     * Returns the annotation that is currently active, which is either the hovered annotation or the selected annotation.
     * @return the currently active annotation
     */
    public AnnotationData getActive() {
        return (this.hoveredAnnotation != null) ? this.hoveredAnnotation : this.selectedAnnotation;
    }

    /**
     * Checks if the given annotation is active, meaning it is either hovered, selected, or linked from the active annotation.
     * @param annotation the annotation to check
     * @return true if the annotation is active, false otherwise
     */
    public boolean isActive(AnnotationData annotation) {
        return (annotation != null) && ((annotation == this.hoveredAnnotation) || (annotation == this.selectedAnnotation) || this.isLinkedFromActive(annotation));
    }

    /**
     * Finds an annotation by its ID.
     * @param id the ID of the annotation to find
     * @return the AnnotationData with the given ID, or null if not found
     */
    public AnnotationData findAnnotation(String id) {
        for (AnnotationData annotation : this.getAnnotations()) {
            if (annotation.getId().equals(id)) {
                return annotation;
            }
        }
        return null;
    }

    /**
     * Returns the annotations that are linked from the currently active annotation or from the hovered link.
     * @return the annotations that are linked by the hovered annotation, or by the hovered link
     */
    public ArrayList<AnnotationData> getLinkedFromActive() {
        ArrayList<AnnotationLink> links = new ArrayList<>();
        AnnotationData active = this.hoveredAnnotation;
        if (active != null) {
            links.addAll(active.getLinks());
        }
        if (this.hoveredLink != null) {
            links.add(this.hoveredLink);
        }
        ArrayList<AnnotationData> linked = new ArrayList<>();
        for (AnnotationLink link : links) {
            if (link.getType() == AnnotationLink.LinkType.ANNOTATION) {
                AnnotationData target = this.findAnnotation(link.getTarget());
                if ((target != null) && (target != active) && !linked.contains(target)) {
                    linked.add(target);
                }
            }
        }
        return linked;
    }

    /**
     * Checks if the given annotation is linked from the currently active annotation or from the hovered link.
     * @param annotation annotation to check
     * @return true if the annotation is linked from the active annotation, false otherwise
     */
    public boolean isLinkedFromActive(AnnotationData annotation) {
        return this.getLinkedFromActive().contains(annotation);
    }

    /**
     * Draw yellow lines from the hovered annotation to the annotations it links, as far as both are shown in the layer.
     * The lines connect the link anchors of the overlay panels; they are translucent unless their link is hovered.
     * @param layer annotation overlay layer
     * @param g2 graphics context to draw on
     */
    public void drawAnnotationConnections(AnnotationOverlayLayer layer, Graphics2D g2) {
        AnnotationData hovered = this.hoveredAnnotation;
        if (hovered == null) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        // Draw lines to linked annotations
        for (AnnotationLink link : hovered.getLinks()) {
            AnnotationData target = (link.getType() == AnnotationLink.LinkType.ANNOTATION) ? this.findAnnotation(link.getTarget()) : null;
            if ((target == null) || (target == hovered)) {
                continue;
            }
            Color base = ANNOTATION_CONNECTION_COLOR;
            g.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (link == this.hoveredLink) ? 255 : 100));
            // Draw lines from all placements of the hovered annotation to all placements of the linked annotation
            for (AnnotationPlacement fromPlacement : hovered.getPlacements()) {
                AnnotationOverlayPanel from = this.getOverlayPanel(layer, fromPlacement);
                if ((from == null) || !from.isShowing()) {
                    continue;
                }
                Point2D fromAnchor = from.getLinkAnchor();
                for (AnnotationPlacement toPlacement : target.getPlacements()) {
                    AnnotationOverlayPanel to = this.getOverlayPanel(layer, toPlacement);
                    if ((to == null) || !to.isShowing()) {
                        continue;
                    }
                    g.draw(new Line2D.Double(fromAnchor, to.getLinkAnchor()));
                }
            }
        }
        g.dispose();
    }

    /**
     * Sets the currently hovered annotation, clearing the hovered link if it changes.
     * @param annotation annotation to set as hovered
     */
    public void setHovered(AnnotationData annotation) {
        if (this.hoveredAnnotation != annotation) {
            this.hoveredAnnotation = annotation;
            this.hoveredLink = null;
            this.notifyActiveChanged();
        }
    }

    /**
     * Returns the link that is currently hovered in an annotation's overlay panel, or null if none.
     * @return the link that is hovered in an annotation's overlay panel, or null
     */
    public AnnotationLink getHoveredLink() {
        return this.hoveredLink;
    }

    /**
     * Sets the link that is currently hovered in an annotation's overlay panel.
     * @param link link to set as hovered
     */
    public void setHoveredLink(AnnotationLink link) {
        if (this.hoveredLink != link) {
            this.hoveredLink = link;
            this.notifyActiveChanged();
        }
    }

    /**
     * Sets the currently selected annotation.
     * @param annotation annotation to set as selected
     */
    public void setSelected(AnnotationData annotation) {
        if (this.selectedAnnotation != annotation) {
            this.selectedAnnotation = annotation;
            this.notifyActiveChanged();
        }
    }

    /**
     * Clears the currently hovered and selected annotations, if any.
     */
    public void clearActive() {
        if ((this.hoveredAnnotation != null) || (this.selectedAnnotation != null)) {
            this.hoveredAnnotation = null;
            this.selectedAnnotation = null;
            this.notifyActiveChanged();
        }
    }

    // ---- rendering ----

    /**
     * Collect the timestamps of the hovered or selected annotation's links and of the hovered link.
     * @param audioPath audio file the timestamps must belong to; null to accept all timestamps (for tabs that do not distinguish audio files)
     * @return timestamps in milliseconds
     */
    public ArrayList<Double> getActiveTimestamps(String audioPath) {
        ArrayList<AnnotationLink> links = new ArrayList<>();
        AnnotationData active = this.getActive();
        if (active != null) {
            links.addAll(active.getLinks());
        }
        if ((this.hoveredLink != null) && !links.contains(this.hoveredLink)) {
            links.add(this.hoveredLink);
        }

        ArrayList<Double> timestamps = new ArrayList<>();
        // Collect timestamps from the links, filtering by type and audio path
        for (AnnotationLink link : links) {
            if ((link.getType() != AnnotationLink.LinkType.TIMESTAMP) || ((audioPath != null) && !audioPath.equals(link.getSource()))) {
                continue;
            }
            try {
                timestamps.add(Double.parseDouble(link.getTarget()));
            } catch (NumberFormatException ignored) {
                // not a valid timestamp
            }
        }
        return timestamps;
    }

    /**
     * Draw a vertical line.
     * @param g2 graphics context to draw on
     * @param x x-coordinate of the line
     * @param top y-coordinate of the top of the line
     * @param bottom y-coordinate of the bottom of the line
     */
    public static void drawTimestampLine(Graphics2D g2, int x, int top, int bottom) {
        Stroke oldStroke = g2.getStroke();
        Color oldColor = g2.getColor();
        g2.setColor(Settings.timestampColor);
        g2.setStroke(new BasicStroke(2f));
        g2.drawLine(x, top, x, bottom);
        g2.setStroke(oldStroke);
        g2.setColor(oldColor);
    }

    /**
     * Draw the lines from the hovered annotation's boxes to its linked score nodes.
     * @param g2 graphics context in image coordinates
     * @param page score page
     * @param viewTransform image-to-screen transform of the score view; the overlay boxes live in screen coordinates
     */
    public void drawAnnotationLinkLines(Graphics2D g2, ScorePage page, AffineTransform viewTransform) {
        AnnotationData activeAnnotation = this.getHovered();
        if (activeAnnotation == null) {
            return;
        }

        AnnotationOverlayLayer scoreLayer = this.projectPane.getScoreFrame().getScoreDisplay().getAnnotationOverlayLayer();
        for (AnnotationPlacement placement : activeAnnotation.getPlacements()) {
            if (placement.getTabType() != AnnotationPlacement.TabType.SCORE) {
                continue;
            }
            AnnotationOverlayPanel overlayPanel = scoreLayer.getOverlayPanel(placement);
            if ((overlayPanel == null) || !overlayPanel.isShowing()) {
                continue;
            }
            Point2D anchor;
            try {
                anchor = viewTransform.createInverse().transform(overlayPanel.getLinkAnchor(), null);
            } catch (NoninvertibleTransformException e) {
                continue;
            }
            this.drawAnnotationLinkLines(g2, page, activeAnnotation, anchor);
        }
    }

    /**
     * Draw the lines from the given annotation's anchor point to its linked score nodes.
     * @param g2 graphics context in image coordinates
     * @param page score page
     * @param annotation annotation whose links to draw
     * @param anchor the point of the annotation box the lines start at, in image coordinates
     */
    public void drawAnnotationLinkLines(Graphics2D g2, ScorePage page, AnnotationData annotation, Point2D anchor) {
        Stroke oldStroke = g2.getStroke();
        Object oldAntialiasing = g2.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        // Draw lines to linked score nodes
        for (AnnotationLink link : annotation.getLinks()) {
            Element linkedScoreElement = this.resolveLinkedScoreElement(link, page);
            if (linkedScoreElement == null) {
                continue;
            }
            ScoreNode linkedNode = page.getNode(linkedScoreElement);
            if (linkedNode == null) {
                continue;
            }

            boolean hovered = (link == this.hoveredLink);
            Color base;
            if (link.getType() == AnnotationLink.LinkType.MSM) {
                base = hovered ? Settings.scoreNoteColorHighlighted : Settings.scoreNoteColor;
            } else {
                base = hovered ? Settings.scorePerformanceColorHighlighted : Settings.scorePerformanceColor;
            }
            g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), hovered ? 255 : 220));
            g2.setStroke(new BasicStroke(hovered ? 9f : 5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            g2.draw(new Line2D.Double(anchor, new Point2D.Double(linkedNode.getX(), linkedNode.getY())));
        }

        g2.setStroke(oldStroke);
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, (oldAntialiasing != null) ? oldAntialiasing : RenderingHints.VALUE_ANTIALIAS_DEFAULT);
    }

    /**
     * Returns the text to display for a given link. For SVG links, it returns the title; for other links, it returns the first description of the SVG element or the ID if no description is available.
     * @param link AnnotationLink for which to get the display text
     * @return the text to display for a link: for SVG links the title, else the first desc of the SVG element, else the id
     */
    public String getLinkText(AnnotationLink link) {
        String text = link.getType() + ": ";
        if (link.getType() == AnnotationLink.LinkType.ANNOTATION) {
            AnnotationData target = this.findAnnotation(link.getTarget());
            return text + ((target != null) ? target.getDisplayTitle() : link.getTarget());
        }
        if (link.getType() == AnnotationLink.LinkType.SVG) {
            String target = link.getTarget();
            int fragmentIndex = target.indexOf('#');
            String file = target.substring(0, fragmentIndex);
            String svgId = target.substring(fragmentIndex + 1);
            for (ScorePage page : this.projectPane.getScore().getAllPages()) {
                for (SvgData svg : page.getSvgs()) {
                    if (file.equals(svg.getFile().getName()) && svg.hasElement(svgId)) {
                        return text + svg.getDisplayText(svgId);
                    }
                }
            }
        }
        return text + link.getTarget();
    }

    /**
     * Resolves the linked score element for a given link and score page. Returns null if the link is not of type MSM or MPM, or if the target is null or empty.
     * @param link AnnotationLink to resolve
     * @param page ScorePage in which to search for the linked element
     * @return the linked Element in the score page, or null if not found
     */
    public Element resolveLinkedScoreElement(AnnotationLink link, ScorePage page) {
        if (link == null) {
            return null;
        }
        String target = link.getTarget();
        if (((link.getType() != AnnotationLink.LinkType.MSM) && (link.getType() != AnnotationLink.LinkType.MPM)) || (target == null) || target.isEmpty()) {
            return null;
        }
        for (Map.Entry<Element, ScoreNode> entry : page.getAllEntries().entrySet()) {
            Element element = entry.getKey();
            if (target.equals(Helper.getAttributeValue("id", element))) {
                return element;
            }
        }
        return null;
    }

    /**
     * Retrieves the overlay layer state for the given annotation overlay layer. Throws an exception if the layer is not registered.
     * @param layer annotation overlay layer to retrieve state for
     * @return the OverlayLayerState associated with the given layer
     */
    private OverlayLayerState getOverlayLayerState(AnnotationOverlayLayer layer) {
        OverlayLayerState state = this.overlayLayers.get(layer);
        if (state == null) {
            throw new IllegalStateException("Annotation overlay layer was not registered.");
        }
        return state;
    }

    /**
     * Creates a default projection for the overlay layer based on its content area.
     * @param state overlay layer state for which to create the projection
     * @return a default AnnotationOverlayLayer.Projection implementation
     */
    private AnnotationOverlayLayer.Projection createDefaultProjection(OverlayLayerState state) {
        return new AnnotationOverlayLayer.Projection() {
            @Override
            public Point anchor(AnnotationPlacement placement) {
                Rectangle area = state.contentArea.get();
                return new Point(
                        area.x + (int) Math.round(placement.getX() * area.width),
                        area.y + (int) Math.round(placement.getY() * area.height));
            }

            @Override
            public void moveTo(AnnotationPlacement placement, Point anchor) {
                Rectangle area = state.contentArea.get();
                placement.setX(Math.max(0.0, Math.min(1.0, (anchor.x - area.x) / (double) Math.max(1, area.width))));
                placement.setY(Math.max(0.0, Math.min(1.0, (anchor.y - area.y) / (double) Math.max(1, area.height))));
            }

            @Override
            public double xUnitToPixel() {
                return Math.max(1, state.contentArea.get().width);
            }

            @Override
            public double yUnitToPixel() {
                return Math.max(1, state.contentArea.get().height);
            }
        };
    }
}
