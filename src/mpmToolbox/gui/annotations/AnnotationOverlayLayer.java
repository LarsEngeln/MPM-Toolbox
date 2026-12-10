package mpmToolbox.gui.annotations;

import com.alee.laf.panel.WebPanel;
import mpmToolbox.projectData.annotations.AnnotationData;
import mpmToolbox.projectData.annotations.AnnotationLink;
import mpmToolbox.projectData.annotations.AnnotationPlacement;

import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.dnd.DropTargetEvent;
import java.awt.dnd.DropTargetListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Hosts the annotation overlays for one tab. The manager owns the overlay panels and presentation state;
 * this layer only forwards configuration and input events.
 * @author Lars Engeln
 */
public class AnnotationOverlayLayer extends WebPanel {
    /**
     * Maps a placement to the coordinate system of the hosting tab.
     */
    public interface Projection {
        /**
         * Projects the given placement to a point in the coordinate system of the hosting tab.
         * @param placement placement to project
         * @return anchor point of the placement in the hosting tab's coordinate system
         */
        Point anchor(AnnotationPlacement placement);

        /**
         * Moves the given placement to the specified anchor point in the coordinate system of the hosting tab.
         * @param placement placement to move
         * @param anchor target anchor point in the hosting tab's coordinate system
         */
        void moveTo(AnnotationPlacement placement, Point anchor);

        /**
         * Transforms from unit coordinates to pixels in the hosting tab's coordinate system.
         * @return factor used to scale placement coordinates to the hosting tab's coordinate system
         */
        default double xUnitToPixel() {
            return 1.0;
        }

        /**
         * Transforms from unit coordinates to pixels in the hosting tab's coordinate system.
         * @return factor used to scale placement coordinates to the hosting tab's coordinate system
         */
        default double yUnitToPixel() {
            return 1.0;
        }

        /**
         * Gets the scaling factor applied to overlay content such as fonts.
         * @return content scaling factor
         */
        default double contentScale() {
            return 1.0;
        }
    }

    private final Component parent;
    private final AnnotationManager manager;

    /**
     * Creates a new annotation overlay layer for the given parent component and annotation manager.
     * @param parent component hosting this overlay layer
     * @param manager annotation manager managing annotations and placements
     * @param tabType type of tab associated with this overlay layer
     */
    public AnnotationOverlayLayer(Component parent, AnnotationManager manager, AnnotationPlacement.TabType tabType) {
        super();
        this.parent = parent;
        this.manager = manager;
        this.setOpaque(false);
        this.setLayout(null);
        this.setAlignmentX(0.5f);
        this.setAlignmentY(0.5f);
        this.manager.registerOverlayLayer(this, tabType);
        this.installListeners();
        this.putClientProperty(mpmToolbox.supplementary.FileDrop.SKIP_PROPERTY, Boolean.TRUE);      // the file drop must not replace the annotation drop target
        this.installDropHandler();
        manager.addChangeListener(this::refresh);
        manager.addActiveListener(this::refresh);
    }

    /**
     * Sets a filter that determines which annotations are displayed in this overlay layer.
     * @param filter predicate returning true for annotations to display
     */
    public void setFilter(Predicate<AnnotationPlacement> filter) {
        this.manager.setOverlayFilter(this, filter);
    }

    /**
     * Sets a condition that controls whether this overlay layer is visible.
     * @param visibleWhen condition returning true when this layer should be visible
     */
    public void setVisibleWhen(BooleanSupplier visibleWhen) {
        this.manager.setOverlayVisibleWhen(this, visibleWhen);
    }

    /**
     * Sets the content area used to position and constrain overlays.
     * @param contentArea supplier returning the current content bounds
     */
    public void setContentArea(Supplier<Rectangle> contentArea) {
        this.manager.setOverlayContentArea(this, contentArea);
    }

    /**
     * Sets coordinate transformations for annotation placements in this layer.
     * @param projection projection mapping placements to and from hosting-tab coordinates
     */
    public void setProjection(Projection projection) {
        this.manager.setOverlayProjection(this, projection);
    }

    /**
     * Sets a resolver that maps mouse events to annotation links.
     * @param linkResolver function resolving a mouse event to a link, or null when no link applies
     */
    public void setLinkResolver(Function<MouseEvent, AnnotationLink> linkResolver) {
        this.manager.setOverlayLinkResolver(this, linkResolver);
    }

    /**
     * Limits annotations dropped or created here to the specified pane.
     * @param paneId identifier of the pane within its tab
     */
    public void setPaneId(String paneId) {
        this.manager.setOverlayPaneId(this, paneId);
    }

    /**
     * Sets an initializer for placements created through this layer.
     * @param initializer callback initializing a newly created placement
     */
    public void setPlacementInitializer(Consumer<AnnotationPlacement> initializer) {
        this.manager.setOverlayPlacementInitializer(this, initializer);
    }

    /**
     * Accept annotations that are dragged from the annotation tree and create a placement for them.
     */
    private void installDropHandler() {
        this.setTransferHandler(new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDrop() && support.isDataFlavorSupported(AnnotationTransferable.FLAVOR) && manager.canDropInto(AnnotationOverlayLayer.this);
            }

            @Override
            public boolean importData(TransferSupport support) {
                if (!this.canImport(support)) {
                    return false;
                }
                try {
                    AnnotationData annotation = (AnnotationData) support.getTransferable().getTransferData(AnnotationTransferable.FLAVOR);
                    return manager.dropAnnotation(AnnotationOverlayLayer.this, annotation, support.getDropLocation().getDropPoint());
                } catch (UnsupportedFlavorException | IOException | ClassCastException e) {
                    return false;
                }
            }
        });
        this.delegateOtherDropsToAncestors();
    }

    /**
     * The transfer handler's drop target covers the whole tab and would reject everything but annotations, which breaks the file drop (e.g. CSV).
     * Therefore, drags that do not carry an annotation are handed to the drop target of the closest ancestor.
     */
    private void delegateOtherDropsToAncestors() {
        final DropTarget swingTarget = this.getDropTarget();
        if (swingTarget == null) {
            return;
        }
        new DropTarget(this, DnDConstants.ACTION_COPY_OR_MOVE, new DropTargetListener() {
            private DropTarget current = null;
            // Note: the target below is only active while an annotation is dragged, so all other drags (files, tab drags of the document pane) skip this layer entirely.

            /*
             * Finds the closest ancestor with a drop target.
             * @return drop target of the closest ancestor, or null if none exists
             */
            private DropTarget ancestorTarget() {
                for (Component c = getParent(); c != null; c = c.getParent()) {
                    if (c.getDropTarget() != null) {
                        return c.getDropTarget();
                    }
                }
                return null;
            }

            /**
             * Chooses the drop target to use based on whether an annotation is being dragged.
             * @param annotation true when an annotation is being dragged, false otherwise
             * @return drop target to use for the current drag operation
             */
            private DropTarget choose(boolean annotation) {
                return annotation ? swingTarget : this.ancestorTarget();
            }

            /**
             * Delegates drag enter events to the chosen drop target.
             * @param e drag enter event
             */
            @Override
            public void dragEnter(DropTargetDragEvent e) {
                this.current = this.choose(e.isDataFlavorSupported(AnnotationTransferable.FLAVOR));
                if (this.current != null) {
                    this.current.dragEnter(e);
                } else {
                    e.rejectDrag();
                }
            }

            /**
             * Delegates drag over events to the chosen drop target.
             * @param e drag over event
             */
            @Override
            public void dragOver(DropTargetDragEvent e) {
                if (this.current != null) {
                    this.current.dragOver(e);
                }
            }

            /**
             * Delegates drop action changed events to the chosen drop target.
             * @param e drop action changed event
             */
            @Override
            public void dropActionChanged(DropTargetDragEvent e) {
                if (this.current != null) {
                    this.current.dropActionChanged(e);
                }
            }

            /**
             * Delegates drag exit events to the chosen drop target.
             * @param e drag exit event
             */
            @Override
            public void dragExit(DropTargetEvent e) {
                if (this.current != null) {
                    this.current.dragExit(e);
                }
                this.current = null;
            }

            /**
             * Delegates drop events to the chosen drop target.
             * @param e drop event
             */
            @Override
            public void drop(DropTargetDropEvent e) {
                DropTarget target = (this.current != null) ? this.current : this.choose(e.isDataFlavorSupported(AnnotationTransferable.FLAVOR));
                this.current = null;
                if (target != null) {
                    target.drop(e);
                } else {
                    e.rejectDrop();
                }
            }
        }) {
            /**
             * Determines whether this drop target is active. It is only active while an annotation is being dragged.
             * @return true when this drop target is active, false otherwise
             */
            @Override
            public boolean isActive() {
                return AnnotationTransferable.isDragging() && super.isActive();
            }
        };
    }

    /**
     * Gets the manager responsible for this layer's annotations.
     * @return annotation manager
     */
    public AnnotationManager getManager() {
        return this.manager;
    }

    /**
     * Gets the component hosting this layer.
     * @return parent component
     */
    public Component getOwner() {
        return this.parent;
    }

    /**
     * Updates the cursor, overlay layout, and repaint state after manager changes.
     */
    private void refresh() {
        this.setCursor(this.manager.isLinking() ? Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR) : null);
        this.sync();
        this.repaint();
        this.parent.repaint();
    }

    /**
     * While the layer is not supposed to show annotations it must not swallow mouse events,
     * so that components underneath (e.g. the spectrogram specification menu) receive them.
     */
    /**
     * Determines whether this layer accepts mouse input at a point.
     * @param x horizontal coordinate within this layer
     * @param y vertical coordinate within this layer
     * @return true when this layer can accept drops at the point
     */
    @Override
    public boolean contains(int x, int y) {
        return this.manager.canDropInto(this) && super.contains(x, y);
    }

    /**
     * Synchronizes overlays and paints their annotation connections.
     * @param g graphics context used for painting
     */
    @Override
    protected void paintComponent(Graphics g) {
        this.sync();
        super.paintComponent(g);
        this.manager.drawAnnotationConnections(this, (java.awt.Graphics2D) g);
    }

    /**
     * Synchronizes overlay panels with the manager's current state.
     */
    public void sync() {
        this.manager.syncOverlayLayer(this);
    }

    /**
     * Gets the overlay panel associated with a placement in this layer.
     * @param placement annotation placement to look up
     * @return matching overlay panel, or null if none exists
     */
    public AnnotationOverlayPanel getOverlayPanel(AnnotationPlacement placement) {
        return this.manager.getOverlayPanel(this, placement);
    }

    /**
     * Handles a mouse event consumed while an annotation link is being created.
     * @param e mouse event to handle
     * @param isClick true when the event is a click rather than a press or drag
     * @return true when link creation consumes the event
     */
    private boolean consumedByLinking(MouseEvent e, boolean isClick) {
        if (!this.manager.isLinking()) {
            return false;
        }
        if (isClick) {
            if (SwingUtilities.isRightMouseButton(e)) {
                this.manager.cancelLinking();
            } else if (SwingUtilities.isLeftMouseButton(e)) {
                this.manager.finishLinking(this.manager.resolveOverlayLink(this, SwingUtilities.convertMouseEvent(this, e, this.parent)));
            }
        }
        return true;
    }

    /**
     * Moves a placement through the manager's coordinate projection.
     * @param placement placement to move
     * @param anchor target anchor point in this layer's coordinates
     */
    void moveTo(AnnotationPlacement placement, Point anchor) {
        this.manager.moveOverlayPlacement(this, placement, anchor);
    }

    /**
     * Dispatches a converted mouse event to the hosting component.
     * @param mouseEvent event to forward
     * @param source component where the event originated
     */
    void forwardToOwner(MouseEvent mouseEvent, Component source) {
        this.parent.dispatchEvent(SwingUtilities.convertMouseEvent(source, mouseEvent, this.parent));
    }

    /**
     * Installs listeners that forward mouse events to the host and handle link creation.
     */
    private void installListeners() {
        MouseAdapter passThrough = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (consumedByLinking(e, true)) {
                    return;
                }
                forwardToOwner(e, AnnotationOverlayLayer.this);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (consumedByLinking(e, false)) {
                    return;
                }
                forwardToOwner(e, AnnotationOverlayLayer.this);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (consumedByLinking(e, false)) {
                    return;
                }
                forwardToOwner(e, AnnotationOverlayLayer.this);
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                forwardToOwner(e, AnnotationOverlayLayer.this);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (consumedByLinking(e, false)) {
                    return;
                }
                forwardToOwner(e, AnnotationOverlayLayer.this);
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                forwardToOwner(e, AnnotationOverlayLayer.this);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                forwardToOwner(e, AnnotationOverlayLayer.this);
            }
        };

        this.addMouseListener(passThrough);
        this.addMouseMotionListener(passThrough);
        this.addMouseWheelListener(mouseWheelEvent -> {
            Point p = SwingUtilities.convertPoint(AnnotationOverlayLayer.this, mouseWheelEvent.getPoint(), this.parent);
            MouseWheelEvent converted = new MouseWheelEvent(
                    this.parent,
                    mouseWheelEvent.getID(),
                    mouseWheelEvent.getWhen(),
                    mouseWheelEvent.getModifiersEx(),
                    p.x,
                    p.y,
                    mouseWheelEvent.getXOnScreen(),
                    mouseWheelEvent.getYOnScreen(),
                    mouseWheelEvent.getClickCount(),
                    mouseWheelEvent.isPopupTrigger(),
                    mouseWheelEvent.getScrollType(),
                    mouseWheelEvent.getScrollAmount(),
                    mouseWheelEvent.getWheelRotation(),
                    mouseWheelEvent.getPreciseWheelRotation());
            this.parent.dispatchEvent(converted);
        });
    }
}
