package mpmToolbox.projectData.annotations;


import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;

/**
 * Project-wide annotation entity with links and visual placements.
 * @author Lars Engeln
 */
public class AnnotationData {
    private String id;
    private String title;
    private String part = "";
    private String category = "";   // not used by the GUI yet
    private String text;
    private String measureFrom = "";
    private String measureTo = "";
    private long createdAt;
    private long updatedAt;
    private final ArrayList<AnnotationLink> links = new ArrayList<>();
    private final ArrayList<AnnotationPlacement> placements = new ArrayList<>();

    /**
     * Creates an annotation with default text.
     */
    public AnnotationData() {
        this("Annotation");
    }

    /**
     * Creates an annotation with the supplied text.
     * @param text initial annotation text
     */
    public AnnotationData(String text) {
        this.id = "annotation-" + UUID.randomUUID();
        this.title = "Annotation";
        this.text = (text == null) ? "" : text;
        long now = Instant.now().toEpochMilli();
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * Gets this annotation's identifier.
     * @return annotation identifier
     */
    public String getId() {
        return this.id;
    }

    /**
     * Sets this annotation's identifier when the value is non-empty.
     * @param id new annotation identifier
     */
    public void setId(String id) {
        if ((id != null) && !id.trim().isEmpty()) {
            this.id = id;
        }
    }

    /**
     * Gets the annotation text.
     * @return annotation text
     */
    public String getText() {
        return this.text;
    }

    /**
     * Gets the annotation title.
     * @return annotation title
     */
    public String getTitle() {
        return this.title;
    }

    /**
     * Sets the annotation title and updates its modification time.
     * @param title new annotation title
     */
    public void setTitle(String title) {
        this.title = (title == null) ? "" : title;
        this.touch();
    }

    /**
     * Gets the part associated with this annotation.
     * @return associated part name
     */
    public String getPart() {
        return this.part;
    }

    /**
     * Sets the associated part and updates the modification time.
     * @param part associated part name
     */
    public void setPart(String part) {
        this.part = (part == null) ? "" : part;
        this.touch();
    }

    /**
     * Gets the annotation category.
     * @return annotation category
     */
    public String getCategory() {
        return this.category;
    }

    /**
     * Sets the annotation category and updates its modification time.
     * @param category new annotation category
     */
    public void setCategory(String category) {
        this.category = (category == null) ? "" : category;
        this.touch();
    }

    /**
     * Gets the first measure associated with this annotation.
     * @return starting measure, or an empty string when unset
     */
    public String getMeasureFrom() {
        return this.measureFrom;
    }

    /**
     * Sets the starting measure and updates the modification time.
     * @param measureFrom starting measure value
     */
    public void setMeasureFrom(String measureFrom) {
        this.measureFrom = normalizeMeasure(measureFrom);
        if (this.measureFrom.isEmpty()) {
            this.measureTo = "";
        }
        this.touch();
    }

    /**
     * Gets the last measure associated with this annotation.
     * @return ending measure, or an empty string when unset
     */
    public String getMeasureTo() {
        return this.measureTo;
    }

    /**
     * Sets the ending measure and updates the modification time.
     * @param measureTo ending measure value
     */
    public void setMeasureTo(String measureTo) {
        this.measureTo = this.measureFrom.isEmpty() ? "" : normalizeMeasure(measureTo);
        this.touch();
    }

    /**
     * Builds a title containing the annotation's part and measure details.
     * @return display title with available part and measure information
     */
    public String getDisplayTitle() {
        String displayTitle = (this.title == null) ? "" : this.title;
        StringBuilder details = new StringBuilder();
        if ((this.part != null) && !this.part.isEmpty()) {
            details.append(this.part);
        }
        if (!this.measureFrom.isEmpty()) {
            if (details.length() > 0) {
                details.append(": ");
            }
            details.append(this.measureFrom);
        }
        if (!this.measureTo.isEmpty()) {
            details.append('-').append(this.measureTo);
        }
        if (details.length() == 0) {
            return displayTitle;
        }
        return displayTitle + " [" + details + "]";
    }

    /**
     * Normalizes a measure value to a supported integer or unknown marker.
     * @param measure measure value to normalize
     * @return normalized measure value, or an empty string when invalid
     */
    private static String normalizeMeasure(String measure) {
        String value = (measure == null) ? "" : measure.trim();
        return value.matches("-?[0-9]+|\\?") ? value : "";
    }

    /**
     * Sets the annotation text and updates its modification time.
     * @param text new annotation text
     */
    public void setText(String text) {
        this.text = (text == null) ? "" : text;
        this.touch();
    }

    /**
     * Gets the creation time.
     * @return creation time in epoch milliseconds
     */
    public long getCreatedAt() {
        return this.createdAt;
    }

    /**
     * Sets the creation time.
     * @param createdAt creation time in epoch milliseconds
     */
    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * Gets the last modification time.
     * @return modification time in epoch milliseconds
     */
    public long getUpdatedAt() {
        return this.updatedAt;
    }

    /**
     * Sets the last modification time.
     * @param updatedAt modification time in epoch milliseconds
     */
    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * Gets the mutable list of links attached to this annotation.
     * @return annotation links
     */
    public ArrayList<AnnotationLink> getLinks() {
        return this.links;
    }

    /**
     * Gets the mutable list of visual placements for this annotation.
     * @return annotation placements
     */
    public ArrayList<AnnotationPlacement> getPlacements() {
        return this.placements;
    }

    /**
     * Adds a link unless it is null or duplicates an existing link.
     * @param link link to add
     */
    public void addLink(AnnotationLink link) {
        if (link == null) {
            return;
        }
        for (AnnotationLink existing : this.links) {
            if ((existing.getType() == link.getType()) && java.util.Objects.equals(existing.getTarget(), link.getTarget())) {
                return;
            }
        }
        this.links.add(link);
        this.touch();
    }

    /**
     * Removes a link by its list index.
     * @param index index of the link to remove
     */
    public void removeLink(int index) {
        if ((index < 0) || (index >= this.links.size())) {
            return;
        }
        this.links.remove(index);
        this.touch();
    }

    /**
     * Adds a visual placement to this annotation.
     * @param placement placement to add
     */
    public void addPlacement(AnnotationPlacement placement) {
        if (placement == null) {
            return;
        }
        this.placements.add(placement);
        this.touch();
    }

    /**
     * Removes a placement by its list index.
     * @param index index of the placement to remove
     */
    public void removePlacement(int index) {
        if ((index < 0) || (index >= this.placements.size())) {
            return;
        }
        this.placements.remove(index);
        this.touch();
    }

    /**
     * Finds the nearest placement matching the requested tab and page.
     * @param tabType tab type to search
     * @param x horizontal position to compare
     * @param y vertical position to compare
     * @param pagePath score page path, used for score placements
     * @param maxDistSquared maximum accepted squared distance
     * @return nearest matching placement within the distance limit, or null when none qualifies
     */
    public AnnotationPlacement findNearestPlacement(AnnotationPlacement.TabType tabType, double x, double y, String pagePath, double maxDistSquared) {
        AnnotationPlacement nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (AnnotationPlacement placement : this.placements) {
            if (placement.getTabType() != tabType) {
                continue;
            }
            if (tabType == AnnotationPlacement.TabType.SCORE) {
                String placementPage = placement.getSource();
                String sought = (pagePath == null) ? "" : pagePath;
                if (!placementPage.equals(sought)) {
                    continue;
                }
            }
            double dist;

            double width = Math.max(1.0, placement.getWidth());
            double height = Math.max(1.0, placement.getHeight());
            double dx = 0.0;
            if (x < placement.getX()) dx = placement.getX() - x;
            else if (x > (placement.getX() + width)) dx = x - (placement.getX() + width);
            double dy = 0.0;
            if (y < placement.getY()) dy = placement.getY() - y;
            else if (y > (placement.getY() + height)) dy = y - (placement.getY() + height);
            dist = (dx * dx) + (dy * dy);

            if (dist < nearestDist) {
                nearestDist = dist;
                nearest = placement;
            }
        }
        if ((nearest == null) || (nearestDist > maxDistSquared)) {
            return null;
        }
        return nearest;
    }

    /**
     * Updates the modification time to the current time.
     */
    public void touch() {
        this.updatedAt = Instant.now().toEpochMilli();
    }

    /**
     * Gets non-empty annotation text suitable for display.
     * @return annotation text, or a default label when text is blank
     */
    public String getDisplayText() {
        if ((this.text == null) || this.text.trim().isEmpty()) {
            return "(Annotation)";
        }
        return this.text;
    }

    /**
     * Returns annotation text when present, otherwise its identifier.
     * @return text representation of this annotation
     */
    @Override
    public String toString() {
        return this.text.isEmpty() ? this.id : this.text;
    }
}
