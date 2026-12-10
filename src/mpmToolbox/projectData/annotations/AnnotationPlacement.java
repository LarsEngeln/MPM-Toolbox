package mpmToolbox.projectData.annotations;


/**
 * One visual placement of an annotation in a specific main tab.
 * @author Lars Engeln
 */
public class AnnotationPlacement {
    public enum TabType {
        SCORE("score"),
        AUDIO("audio"),
        ANALYTICS("analytics");

        private final String xmlValue;

        /**
         * Creates a tab type with its serialized XML value.
         * @param xmlValue value used to represent this type in XML
         */
        TabType(String xmlValue) {
            this.xmlValue = xmlValue;
        }

        /**
         * Gets the XML value for this tab type.
         * @return serialized XML value
         */
        public String toXmlValue() {
            return this.xmlValue;
        }

        /**
         * Resolves a tab type from its XML value.
         * @param value XML value to resolve
         * @return matching tab type, or score when no value matches
         */
        public static TabType fromXmlValue(String value) {
            if (value == null) {
                return SCORE;
            }
            for (TabType type : values()) {
                if (type.xmlValue.equals(value)) {
                    return type;
                }
            }
            return SCORE;
        }
    }

    private TabType tabType;

    /** Coordinates and size in the placement's tab-specific coordinate system. */
    private double x;
    private double y;
    private double width;
    private double height;
    private String source;
    private String pane = "";       // identifies the pane within the tab (e.g. "spectrogram")

    /**
     * Creates a placement with tab, geometry, and source information.
     * @param tabType tab containing the placement
     * @param x horizontal position
     * @param y vertical position
     * @param width placement width
     * @param height placement height
     * @param source source associated with the placement, such as a score page or audio file
     */
    public AnnotationPlacement(TabType tabType, double x, double y, double width, double height, String source) {
        this.tabType = (tabType == null) ? TabType.SCORE : tabType;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.source = (source == null) ? "" : source;
    }

    /**
     * Gets the tab containing this placement.
     * @return tab type
     */
    public TabType getTabType() {
        return this.tabType;
    }

    /**
     * Sets the tab type when the value is non-null.
     * @param tabType new tab type
     */
    public void setTabType(TabType tabType) {
        if (tabType != null) {
            this.tabType = tabType;
        }
    }

    /**
     * Gets the horizontal position.
     * @return x coordinate
     */
    public double getX() {
        return this.x;
    }

    /**
     * Sets the horizontal position.
     * @param x new x coordinate
     */
    public void setX(double x) {
        this.x = x;
    }

    /**
     * Gets the vertical position.
     * @return y coordinate
     */
    public double getY() {
        return this.y;
    }

    /**
     * Sets the vertical position.
     * @param y new y coordinate
     */
    public void setY(double y) {
        this.y = y;
    }

    /**
     * Gets the placement width.
     * @return width in tab-specific units
     */
    public double getWidth() {
        return this.width;
    }

    /**
     * Sets the placement width.
     * @param width new width in tab-specific units
     */
    public void setWidth(double width) {
        this.width = width;
    }

    /**
     * Gets the placement height.
     * @return height in tab-specific units
     */
    public double getHeight() {
        return this.height;
    }

    /**
     * Sets the placement height.
     * @param height new height in tab-specific units
     */
    public void setHeight(double height) {
        this.height = height;
    }

    /**
     * Gets the source associated with this placement.
     * @return source path or identifier
     */
    public String getSource() {
        return this.source;
    }

    /**
     * Sets the source associated with this placement.
     * @param source source path or identifier
     */
    public void setSource(String source) {
        this.source = (source == null) ? "" : source;
    }

    /**
     * Gets the pane identifier within the tab.
     * @return pane identifier, or an empty string when unset
     */
    public String getPane() {
        return this.pane;
    }

    /**
     * Sets the pane identifier within the tab.
     * @param pane new pane identifier
     */
    public void setPane(String pane) {
        this.pane = (pane == null) ? "" : pane;
    }
}
