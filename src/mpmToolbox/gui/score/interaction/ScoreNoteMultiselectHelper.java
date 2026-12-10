package mpmToolbox.gui.score.interaction;

import mpmToolbox.gui.msmTree.MsmTree;
import mpmToolbox.gui.msmTree.MsmTreeNode;
import mpmToolbox.projectData.score.ScoreNode;
import nu.xom.Element;

import javax.swing.tree.TreePath;
import java.awt.*;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;

/**
 * Helper for Shift-drag note multi-selection in the score view.
 * @author Lars Engeln
 */
public class ScoreNoteMultiselectHelper {
    private final MsmTree msmTree;
    private Point selectionRectStart = null;
    private Rectangle selectionRect = null;

    /**
     * Creates a new instance of ScoreNoteMultiselectHelper.
     * @param msmTree MSM tree
     */
    public ScoreNoteMultiselectHelper(MsmTree msmTree) {
        this.msmTree = msmTree;
    }

    /**
     * Returns true if a selection rectangle is currently being drawn.
     * @return true if a selection rectangle is active, false otherwise.
     */
    public boolean isSelecting() {
        return this.selectionRectStart != null;
    }

    /**
     * Starts a new selection rectangle at the given point.
     * @param startPoint starting point of the selection rectangle
     */
    public void start(Point startPoint) {
        this.selectionRectStart = startPoint;
        this.selectionRect = new Rectangle(startPoint.x, startPoint.y, 0, 0);
    }

    /**
     * Updates the selection rectangle based on the current mouse position.
     * @param currentPoint current mouse position
     */
    public void update(Point currentPoint) {
        if (this.selectionRectStart == null)
            return;
        this.selectionRect = makeRectangle(this.selectionRectStart, currentPoint);
    }

    /**
     * Finishes the selection and selects the nodes within the selection rectangle.
     * @param scoreNodes set of score nodes to consider for selection
     * @return a list of selected nodes
     */
    public ArrayList<Map.Entry<Element, ScoreNode>> finishAndSelect(Set<Map.Entry<Element, ScoreNode>> scoreNodes) {
        if (this.selectionRect == null)
            return null;

        ArrayList<Map.Entry<Element, ScoreNode>> selectedNodes = new ArrayList<>();

        ArrayList<TreePath> paths = new ArrayList<>();
        for (Map.Entry<Element, ScoreNode> entry : scoreNodes) {
            Element element = entry.getKey();
            if (!"note".equals(element.getLocalName()))
                continue;

            ScoreNode node = entry.getValue();
            if (!this.selectionRect.contains(node.getX(), node.getY()))
                continue;

            selectedNodes.add(entry);

            MsmTreeNode msmTreeNode = this.msmTree.findNode(element, true);
            if ((msmTreeNode != null) && (msmTreeNode.getType() == MsmTreeNode.XmlNodeType.note))
                paths.add(msmTreeNode.getTreePath());
        }

        if (paths.isEmpty()) {
            deselect();
        } else {
            this.msmTree.setSelectionPaths(paths.toArray(new TreePath[0]));
        }

        this.clear();

        return selectedNodes;
    }

    /**
     * Deselects all currently selected nodes in the MSM tree.
     */
    public void deselect() {
        this.msmTree.clearSelection();
    }

    /**
     * Clears the current selection rectangle.
     */
    public void clear() {
        this.selectionRectStart = null;
        this.selectionRect = null;
    }

    /**
     * Paints the selection rectangle.
     * @param g2 the graphics context
     * @param yWidth the width of the y-axis
     */
    public void paintSelectionRectangle(Graphics2D g2, int yWidth) {
        if (this.selectionRect == null)
            return;

        Composite savedComposite = g2.getComposite();
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.22f));
        g2.setColor(Color.YELLOW);
        g2.fillRect(this.selectionRect.x, this.selectionRect.y, this.selectionRect.width, this.selectionRect.height);
        g2.setComposite(savedComposite);
        g2.setColor(Color.YELLOW.darker());
        g2.setStroke(new BasicStroke(Math.max(1.0f, yWidth / 6.0f)));
        g2.drawRect(this.selectionRect.x, this.selectionRect.y, this.selectionRect.width, this.selectionRect.height);
    }

    /**
     * Returns a list of currently selected MSM notes.
     * @return a list of selected MSM notes
     */
    public ArrayList<Element> getSelectedMsmNotes() {
        ArrayList<Element> selected = new ArrayList<>();
        TreePath[] selectedPaths = this.msmTree.getSelectionPaths();
        if (selectedPaths == null)
            return selected;

        for (TreePath path : selectedPaths) {
            MsmTreeNode node = this.msmTree.getNodeForPath(path);
            if ((node != null) && (node.getType() == MsmTreeNode.XmlNodeType.note))
                selected.add((Element) node.getUserObject());
        }
        return selected;
    }

    /**
     * Returns the number of currently selected MSM notes.
     * @return number of selected MSM notes
     */
    public int getNumOfSelectedNodes() {
        ArrayList<Element> selectedNotes = this.getSelectedMsmNotes();
        return (selectedNotes != null) ? selectedNotes.size() : 0;
    }

    /**
     * Returns true if there are any selected MSM notes.
     * @return true if there are selected notes, false otherwise
     */
    public boolean hasSelection() {
        return this.getNumOfSelectedNodes() > 0;
    }

    /**
     * Checks if the given element is contained in the list by reference.
     * @param list list of elements
     * @param element element to check
     * @return true if the element is in the list, false otherwise
     */
    public boolean containsReference(ArrayList<Element> list, Element element) {
        for (Element candidate : list)
            if (candidate == element)
                return true;
        return false;
    }

    /**
     * Creates a rectangle from two points.
     * @param start starting point
     * @param end ending point
     * @return a rectangle defined by the two points
     */
    private static Rectangle makeRectangle(Point start, Point end) {
        int x = Math.min(start.x, end.x);
        int y = Math.min(start.y, end.y);
        int width = Math.abs(end.x - start.x);
        int height = Math.abs(end.y - start.y);
        return new Rectangle(x, y, width, height);
    }
}
