package mpmToolbox.projectData.annotations;


/**
 * One typed ID-based link attached to an annotation.
 * @author Lars Engeln
 */
public class AnnotationLink {
    /**
     * The type of a link. How a link is resolved and displayed is up to the tabs.
     */
    public enum LinkType {
        /** an MSM element, target holds its id */
        MSM("msm"),
        /** an MPM element, target holds its id */
        MPM("mpm"),
        /** an SVG element, target holds the URI "file.svg#id" */
        SVG("svg"),
        /** a point in time, target holds the timestamp in milliseconds */
        TIMESTAMP("timestamp"),
        /** a time range, target holds "begin,end" in milliseconds */
        TIME_RANGE("timeRange"),
        /** a rectangle on a score page, target holds the relative "x,y,width,height,pagePath" */
        SCORE_AREA("scoreArea"),
        /** a rectangle in the spectrogram, target holds the relative "x,y,width,height" */
        SPECTROGRAM_AREA("spectrogramArea"),
        /** another annotation, target holds its id */
        ANNOTATION("annotation");

        private final String xmlValue;

        /**
         * Creates a link type with its serialized XML value.
         * @param xmlValue value used to represent this type in XML
         */
        LinkType(String xmlValue) {
            this.xmlValue = xmlValue;
        }

        /**
         * Gets the XML value for this link type.
         * @return serialized XML value
         */
        public String getXmlValue() {
            return this.xmlValue;
        }

        /**
         * Finds a link type from its serialized XML value.
         * @param value XML value to resolve
         * @return matching link type, or timestamp when no value matches
         */
        public static LinkType fromXmlValue(String value) {
            for (LinkType type : values()) {
                if (type.xmlValue.equals(value)) {
                    return type;
                }
            }
            return TIMESTAMP;
        }
    }
    private LinkType type;
    private String target;
    private String source = "";
    private boolean resolved;

    /**
     * Gets the audio file referenced by a timestamp or time-range link.
     * @return source file path, or an empty string when unknown
     */
    public String getSource() {
        return this.source;
    }

    /**
     * Sets the audio file referenced by a timestamp or time-range link.
     * @param source source file path
     */
    public void setSource(String source) {
        this.source = (source == null) ? "" : source;
    }

    /**
     * Creates a resolved link of the specified type.
     * @param type link type
     * @param target type-specific target value
     */
    public AnnotationLink(LinkType type, String target) {
        this(type, target, true);
    }

    /**
     * Creates a link with an explicit resolution state.
     * @param type link type
     * @param target type-specific target value
     * @param resolved true when the target is known to resolve
     */
    public AnnotationLink(LinkType type, String target, boolean resolved) {
        this.type = (type == null) ? LinkType.TIMESTAMP : type;
        this.target = (target == null) ? "" : target;
        this.resolved = resolved;
    }

    /**
     * Gets this link's type.
     * @return link type
     */
    public LinkType getType() {
        return this.type;
    }

    /**
     * Sets this link's type when the value is non-null.
     * @param type new link type
     */
    public void setType(LinkType type) {
        if (type != null) {
            this.type = type;
        }
    }

    /**
     * Gets this link's type-specific target value.
     * @return link target
     */
    public String getTarget() {
        return this.target;
    }

    /**
     * Sets this link's type-specific target value.
     * @param target new link target
     */
    public void setTarget(String target) {
        this.target = (target == null) ? "" : target;
    }

    /**
     * Checks whether this link's target is resolved.
     * @return true when the target is resolved
     */
    public boolean isResolved() {
        return this.resolved;
    }

    /**
     * Updates whether this link's target is resolved.
     * @param resolved true when the target is resolved
     */
    public void setResolved(boolean resolved) {
        this.resolved = resolved;
    }
}
