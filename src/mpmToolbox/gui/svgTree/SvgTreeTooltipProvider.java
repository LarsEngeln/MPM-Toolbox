package mpmToolbox.gui.svgTree;

import com.alee.laf.tree.TreeCellArea;
import com.alee.laf.tree.TreeToolTipProvider;

import javax.swing.*;

/**
 * Tooltip provider for SVG tree nodes.
 *
 * @author Lars Engeln
 */
public class SvgTreeTooltipProvider extends TreeToolTipProvider<SvgTreeNode> {

    /**
     * Returns the tooltip text for the given tree cell area.
     * @param component the tree component
     * @param area the tree cell area
     * @return the tooltip text
     */
    @Override
    protected String getToolTipText(JTree component, TreeCellArea<SvgTreeNode, JTree> area) {
        return this.getValue(component, area).getTooltipText();
    }
}

