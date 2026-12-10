package mpmToolbox.gui.annotations;

import mpmToolbox.projectData.annotations.AnnotationData;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;

/**
 * Carries an annotation from the annotation tree to the panes (within the same JVM).
 * @author Lars Engeln
 */
public class AnnotationTransferable implements Transferable {
    public static final DataFlavor FLAVOR = new DataFlavor(DataFlavor.javaJVMLocalObjectMimeType + ";class=" + AnnotationData.class.getName(), "Annotation");

    private static volatile boolean dragging = false;

    /**
     * Checks whether an annotation drag from the annotation tree is active.
     * @return true while an annotation drag is active
     */
    public static boolean isDragging() {
        return dragging;
    }

    /**
     * Updates whether an annotation drag is active.
     * @param value true while an annotation is being dragged from the tree
     */
    public static void setDragging(boolean value) {
        dragging = value;
    }

    private final AnnotationData annotation;

    /**
     * Creates a transferable for an annotation.
     * @param annotation annotation to transfer
     */
    public AnnotationTransferable(AnnotationData annotation) {
        this.annotation = annotation;
    }

    /**
     * Gets the data flavors supported by this transferable.
     * @return array containing the annotation flavor
     */
    @Override
    public DataFlavor[] getTransferDataFlavors() {
        return new DataFlavor[]{FLAVOR};
    }

    /**
     * Checks whether a data flavor is supported.
     * @param flavor flavor to check
     * @return true when the requested flavor is the annotation flavor
     */
    @Override
    public boolean isDataFlavorSupported(DataFlavor flavor) {
        return FLAVOR.equals(flavor);
    }

    /**
     * Gets the annotation represented by the requested flavor.
     * @param flavor requested data flavor
     * @return transferred annotation
     */
    @Override
    public Object getTransferData(DataFlavor flavor) {
        return this.annotation;
    }
}
