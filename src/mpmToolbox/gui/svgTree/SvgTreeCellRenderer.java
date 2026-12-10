package mpmToolbox.gui.svgTree;

import com.alee.api.annotations.NotNull;
import com.alee.api.annotations.Nullable;
import com.alee.extended.tree.WebExTree;
import com.alee.laf.tree.TreeNodeParameters;
import com.alee.laf.tree.WebTreeCellRenderer;

import javax.swing.*;

/**
 * Cell renderer for the SVG tree.
 *
 * @author Lars Engeln
 */
public class SvgTreeCellRenderer
        extends WebTreeCellRenderer<SvgTreeNode, WebExTree<SvgTreeNode>,
        TreeNodeParameters<SvgTreeNode, WebExTree<SvgTreeNode>>> {

    /**
     * Returns the text to display for the given tree node.
     * @param parameters the tree node parameters
     * @return the text for the node
     */
    @Override
    @Nullable
    protected String textForValue(
            @NotNull TreeNodeParameters<SvgTreeNode, WebExTree<SvgTreeNode>> parameters) {
        return parameters.node().getText(parameters);
    }

    /**
     * Returns the icon to display for the given tree node.
     * @param parameters the tree node parameters
     * @return the icon for the node
     */
    @Override
    @Nullable
    protected Icon iconForValue(
            @NotNull TreeNodeParameters<SvgTreeNode, WebExTree<SvgTreeNode>> parameters) {
        return parameters.node().getNodeIcon(parameters);
    }
}

