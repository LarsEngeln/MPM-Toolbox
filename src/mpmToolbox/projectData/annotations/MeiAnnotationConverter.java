package mpmToolbox.projectData.annotations;

import nu.xom.Attribute;
import nu.xom.Element;
import nu.xom.Elements;
import nu.xom.Node;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts annotations to and from the annotations section of an MPR.
 * The annotations element has no namespace. It contains a score element in the MEI namespace, followed by one
 * non-MEI placement element per annotation placement, for example:
 * &lt;placement id="annot-id" tab="score" source="page.svg" x="-0.2" y="0.4" w="0.1" h="0.2"/&gt;
 * (relative values, except x of the audio tab, which is a time in milliseconds; start and end instead of x, y, w, h denote a range, x and y only a point; source is the score page or audio file).
 * Times (when, clip) are written into one recording per audio file, which names the file in an avFile element.
 *
 * Mapping:
 * - id, title, text, category, part: annot/@xml:id, annot/title, annot/p, annot/@type, annot/locus
 * - createdAt, updatedAt: annot/date[@type='created'|'updated']/@isodate
 * - measureFrom, measureTo: annot/@tstamp and annot/@tstamp2, written as "{measure}m+0"
 * - links: annot/@plist, in their original order; the first and the last MSM/MPM link are also annot/@startid and annot/@endid
 * Area coordinates (0..1) are mapped to rounded integers within the configured coordinate range and clamped to the page.
 * IDs of generated helper elements are opaque; the meaning of a reference is always determined by the referenced element.
 * @author Lars Engeln
 */
public class MeiAnnotationConverter {
    public static final String MEI_NS = "http://www.music-encoding.org/ns/mei";
    public static final int COORDINATE_RANGE = 1_000_000;

    private static final String XML_NS = "http://www.w3.org/XML/1998/namespace";
    private static final String SURFACE_SCORE_PAGE = "scorePage";
    private static final String SURFACE_AUDIO = "audioSpectrogram";
    private static final String ZONE_REFERENCE = "annotationReference";
    private static final String TIME_TYPE = "smil";

    private static final Pattern XML_ID = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_.\\-]*");
    private static final Pattern SMIL_MS = Pattern.compile("(\\d+(?:\\.\\d+)?)ms");
    private static final Pattern MEASURE = Pattern.compile("(-?\\d+|\\?)m\\+0");

    /**
     * Prevents instantiation of this utility class.
     */
    private MeiAnnotationConverter() {
    }

    // ---------------------------------------------------------------- annotation -> XML

    /**
     * Converts annotations to an MPR annotations element.
     * @param annotations annotations to serialize
     * @return XML element containing the serialized annotations and placements
     * @throws IllegalArgumentException if an annotation cannot be represented validly
     */
    public static Element toXML(Collection<? extends AnnotationData> annotations) {
        Objects.requireNonNull(annotations, "annotations");
        Element root = new Element("annotations");
        Element score = createMeiElement("score");
        Element facsimile = createMeiElement("facsimile");

        Set<String> usedIds = new HashSet<>();
        for (AnnotationData annotation : annotations) {
            requireXmlId(annotation.getId(), "annotation id");
            if (!usedIds.add(annotation.getId())) {
                throw new IllegalArgumentException("duplicate xml:id " + annotation.getId());
            }
        }

        Map<String, Element> surfaces = new LinkedHashMap<>();
        Map<String, Element> recordings = new LinkedHashMap<>();
        List<Element> annotElements = new ArrayList<>();
        List<Element> placements = new ArrayList<>();
        for (AnnotationData annotation : annotations) {
            annotElements.add(annotationToXml(annotation, recordings, surfaces, usedIds));
            for (AnnotationPlacement placement : annotation.getPlacements()) {
                placements.add(placementToXml(annotation.getId(), placement));
            }
        }

        for (Element recording : recordings.values()) score.appendChild(recording);
        if (!surfaces.isEmpty()) {
            for (Element surface : surfaces.values()) facsimile.appendChild(surface);
            score.appendChild(facsimile);
        }
        for (Element annot : annotElements) score.appendChild(annot);
        root.appendChild(score);
        for (Element placement : placements) root.appendChild(placement);
        return root;
    }

    /**
     * Serializes one annotation and registers any recording or surface elements it needs.
     * @param data annotation to serialize
     * @param recordings recordings indexed by audio source
     * @param surfaces surfaces indexed by type and source
     * @param usedIds identifiers already used in the document
     * @return serialized MEI annotation element
     */
    private static Element annotationToXml(AnnotationData data, Map<String, Element> recordings, Map<String, Element> surfaces, Set<String> usedIds) {
        Element annot = createMeiElement("annot");
        setXmlId(annot, data.getId());
        if (!data.getCategory().isEmpty()) {
            annot.addAttribute(new Attribute("type", data.getCategory()));
        }

        writeMeasures(annot, data);

        List<String> plist = new ArrayList<>();
        String startId = null;
        String endId = null;
        for (AnnotationLink link : data.getLinks()) {
            plist.add(linkToToken(link, recordings, surfaces, usedIds));
            if ((link.getType() == AnnotationLink.LinkType.MSM) || (link.getType() == AnnotationLink.LinkType.MPM)) {
                if (startId == null) startId = "#" + link.getTarget();
                endId = "#" + link.getTarget();
            }
        }
        if (startId != null) {
            annot.addAttribute(new Attribute("startid", startId));
            annot.addAttribute(new Attribute("endid", endId));
        }
        if (!plist.isEmpty()) {
            annot.addAttribute(new Attribute("plist", String.join(" ", plist)));
        }

        if (!data.getPart().isEmpty()) {
            Element locus = createMeiElement("locus");
            locus.appendChild(data.getPart());
            annot.appendChild(locus);
        }
        Element title = createMeiElement("title");
        title.appendChild(data.getTitle());
        annot.appendChild(title);
        Element p = createMeiElement("p");
        p.appendChild(data.getText());
        annot.appendChild(p);
        annot.appendChild(dateToXml("created", data.getCreatedAt()));
        annot.appendChild(dateToXml("updated", data.getUpdatedAt()));
        return annot;
    }

    /**
     * Creates a MEI date element from an epoch timestamp.
     * @param type date type, such as created or updated
     * @param epochMillis timestamp in epoch milliseconds
     * @return serialized date element
     */
    private static Element dateToXml(String type, long epochMillis) {
        Element date = createMeiElement("date");
        date.addAttribute(new Attribute("type", type));
        date.addAttribute(new Attribute("isodate", Instant.ofEpochMilli(epochMillis).toString()));
        return date;
    }

    /**
     * Writes measure bounds from an annotation onto its MEI element.
     * @param annot MEI annotation element to update
     * @param data annotation supplying measure bounds
     */
    private static void writeMeasures(Element annot, AnnotationData data) {
        if (!data.getMeasureFrom().isEmpty()) {
            annot.addAttribute(new Attribute("tstamp", data.getMeasureFrom() + "m+0"));
            if (!data.getMeasureTo().isEmpty()) {
                annot.addAttribute(new Attribute("tstamp2", data.getMeasureTo() + "m+0"));
            }
        }
    }

    /**
     * Serializes a link and returns its plist reference token.
     * @param link link to serialize
     * @param recordings recordings indexed by audio source
     * @param surfaces surfaces indexed by type and source
     * @param usedIds identifiers already used in the document
     * @return serialized reference token
     */
    private static String linkToToken(AnnotationLink link, Map<String, Element> recordings, Map<String, Element> surfaces, Set<String> usedIds) {
        String target = link.getTarget();
        switch (link.getType()) {
            case MSM:
            case MPM:
                requireXmlId(target, link.getType() + " element id");
                return "#" + target;
            case SVG:
                return svgTargetToUri(target);
            case TIMESTAMP:
                return "#" + timestampToWhen(target, getRecording(recordings, link.getSource(), usedIds), usedIds);
            case TIME_RANGE:
                return "#" + timeRangeToClip(target, getRecording(recordings, link.getSource(), usedIds), usedIds);
            case ANNOTATION:
                requireXmlId(target, "annotation id");
                return "#" + target;
            case SCORE_AREA:
            case SPECTROGRAM_AREA:
                return "#" + areaToZone(link, surfaces, usedIds);
            default:
                throw new IllegalArgumentException("unsupported link type " + link.getType());
        }
    }

    /**
     * Gets or creates a recording for an audio source.
     * @param recordings recordings indexed by source
     * @param source audio source path, or empty when unknown
     * @param usedIds identifiers already used in the document
     * @return recording element for the source
     */
    private static Element getRecording(Map<String, Element> recordings, String source, Set<String> usedIds) {
        Element recording = recordings.get(source);
        if (recording == null) {
            recording = createMeiElement("recording");
            setXmlId(recording, newId("recording", usedIds));
            if (!source.isEmpty()) {
                Element avFile = createMeiElement("avFile");
                avFile.addAttribute(new Attribute("target", source));
                String mimeType = mimeTypeOf(source);
                if (mimeType != null) {
                    avFile.addAttribute(new Attribute("mimetype", mimeType));
                }
                recording.appendChild(avFile);
            }
            recordings.put(source, recording);
        }
        return recording;
    }

    /**
     * Infers a MIME type from a common audio filename extension.
     * @param source audio source path
     * @return inferred MIME type, or null when the extension is unknown
     */
    private static String mimeTypeOf(String source) {
        String lower = source.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".flac")) return "audio/flac";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".aif") || lower.endsWith(".aiff")) return "audio/aiff";
        return null;
    }

    /**
     * Creates a MEI when element for an absolute timestamp.
     * @param target timestamp in milliseconds
     * @param recording recording that will contain the element
     * @param usedIds identifiers already used in the document
     * @return identifier assigned to the new when element
     */
    private static String timestampToWhen(String target, Element recording, Set<String> usedIds) {
        double ms = parseMillis(target);
        Element when = createMeiElement("when");
        String id = newId("time", usedIds);
        setXmlId(when, id);
        when.addAttribute(new Attribute("absolute", millisToSmil(ms)));
        when.addAttribute(new Attribute("abstype", TIME_TYPE));
        recording.appendChild(when);
        return id;
    }

    /**
     * Creates a MEI clip element for a time range.
     * @param target comma-separated begin and end times in milliseconds
     * @param recording recording that will contain the element
     * @param usedIds identifiers already used in the document
     * @return identifier assigned to the new clip element
     */
    private static String timeRangeToClip(String target, Element recording, Set<String> usedIds) {
        String[] parts = target.split(",", -1);
        if (parts.length != 2) {
            throw new IllegalArgumentException("invalid time range '" + target + "', expected 'begin,end'");
        }
        double begin = parseMillis(parts[0]);
        double end = parseMillis(parts[1]);
        if (begin >= end) {
            throw new IllegalArgumentException("invalid clip, begin must be less than end: " + target);
        }
        Element clip = createMeiElement("clip");
        String id = newId("clip", usedIds);
        setXmlId(clip, id);
        clip.addAttribute(new Attribute("begin", millisToSmil(begin)));
        clip.addAttribute(new Attribute("end", millisToSmil(end)));
        clip.addAttribute(new Attribute("betype", TIME_TYPE));
        recording.appendChild(clip);
        return id;
    }

    /**
     * Creates a MEI zone for a score-page or spectrogram area link.
     * @param link area link to serialize
     * @param surfaces surfaces indexed by type and source
     * @param usedIds identifiers already used in the document
     * @return identifier assigned to the new zone
     */
    private static String areaToZone(AnnotationLink link, Map<String, Element> surfaces, Set<String> usedIds) {
        boolean score = link.getType() == AnnotationLink.LinkType.SCORE_AREA;
        String[] parts = link.getTarget().split(",", score ? 5 : 4);
        if (parts.length != (score ? 5 : 4)) {
            throw new IllegalArgumentException("invalid area '" + link.getTarget() + "', expected 'x,y,width,height" + (score ? ",pagePath" : "") + "'");
        }
        double[] rect = new double[4];
        for (int i = 0; i < 4; ++i) {
            rect[i] = parseDouble(parts[i], "area coordinate");
        }
        String page = score ? parts[4] : "";
        if (score && page.isEmpty()) {
            throw new IllegalArgumentException("score area without page: " + link.getTarget());
        }
        Element zone = newZone(getSurface(surfaces, score ? SURFACE_SCORE_PAGE : SURFACE_AUDIO, page), ZONE_REFERENCE, usedIds);
        writeRect(zone, rect[0], rect[1], rect[2], rect[3]);
        return getXmlId(zone);
    }

    /**
     * Serializes a visual placement as a placement element.
     * @param annotationId identifier of the owning annotation
     * @param placement placement to serialize
     * @return serialized placement element
     */
    private static Element placementToXml(String annotationId, AnnotationPlacement placement) {
        Element e = new Element("placement");
        e.addAttribute(new Attribute("id", annotationId));
        e.addAttribute(new Attribute("tab", placement.getTabType().toXmlValue()));
        if (!placement.getSource().isEmpty()) {
            e.addAttribute(new Attribute("source", placement.getSource()));
        }
        if (!placement.getPane().isEmpty()) {
            e.addAttribute(new Attribute("pane", placement.getPane()));
        }

        e.addAttribute(new Attribute("x", finite(placement.getX())));
        e.addAttribute(new Attribute("y", finite(placement.getY())));
        e.addAttribute(new Attribute("w", finite(placement.getWidth())));
        e.addAttribute(new Attribute("h", finite(placement.getHeight())));

        return e;
    }

    /**
     * Formats a finite coordinate value.
     * @param value value to format
     * @return decimal representation of the value
     * @throws IllegalArgumentException if the value is not finite
     */
    private static String finite(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("invalid placement value " + value);
        }
        return Double.toString(value);
    }

    /**
     * Gets or creates a MEI surface for a source.
     * @param surfaces surfaces indexed by type and source
     * @param type surface type
     * @param page source path, or empty when unavailable
     * @return surface element for the requested source
     */
    private static Element getSurface(Map<String, Element> surfaces, String type, String page) {
        String key = type + "\u0000" + page;
        Element surface = surfaces.get(key);
        if (surface == null) {
            surface = createMeiElement("surface");
            setXmlId(surface, "surface-" + UUID.randomUUID());
            surface.addAttribute(new Attribute("type", type));
            surface.addAttribute(new Attribute("ulx", "0"));
            surface.addAttribute(new Attribute("uly", "0"));
            surface.addAttribute(new Attribute("lrx", Integer.toString(COORDINATE_RANGE)));
            surface.addAttribute(new Attribute("lry", Integer.toString(COORDINATE_RANGE)));
            if (!page.isEmpty()) {
                Element graphic = createMeiElement("graphic");
                graphic.addAttribute(new Attribute("target", page));
                surface.appendChild(graphic);
            }
            surfaces.put(key, surface);
        }
        return surface;
    }

    /**
     * Creates a typed zone within a surface.
     * @param surface surface to contain the zone
     * @param type zone type
     * @param usedIds identifiers already used in the document
     * @return newly created zone element
     */
    private static Element newZone(Element surface, String type, Set<String> usedIds) {
        Element zone = createMeiElement("zone");
        setXmlId(zone, newId("zone", usedIds));
        zone.addAttribute(new Attribute("type", type));
        surface.appendChild(zone);
        return zone;
    }

    // ---------------------------------------------------------------- XML -> annotation

    /**
     * Converts an MPR annotations element to annotation data.
     * @param annotations annotations element containing MEI data and placement elements
     * @param msmHasId predicate checking whether an identifier exists in the MSM, or null when no MSM is available
     * @param mpmHasId predicate checking whether an identifier exists in the MPM, or null when no MPM is available
     * @return parsed annotations
     * @throws IllegalArgumentException if the XML is invalid, contains dangling, unknown or ambiguous references
     */
    public static ArrayList<AnnotationData> fromXML(Element annotations, Predicate<String> msmHasId, Predicate<String> mpmHasId) {
        if ((annotations == null) || !"annotations".equals(annotations.getLocalName())) {
            throw new IllegalArgumentException("expected an annotations element");
        }
        Predicate<String> msm = (msmHasId == null) ? id -> false : msmHasId;
        Predicate<String> mpm = (mpmHasId == null) ? id -> false : mpmHasId;

        Element score = annotations.getFirstChildElement("score", MEI_NS);
        if (score == null) {
            throw new IllegalArgumentException("annotations without a score element in the namespace " + MEI_NS);
        }

        // phase 1: index all xml:ids and the surfaces of the zones
        Map<String, Element> ids = new HashMap<>();
        Map<Element, Element> zoneSurfaces = new IdentityHashMap<>();
        indexIds(score, ids, zoneSurfaces);

        // phase 2: parse the annotations and resolve their references
        ArrayList<AnnotationData> result = new ArrayList<>();
        Map<String, AnnotationData> byId = new HashMap<>();
        Elements annots = score.getChildElements("annot", MEI_NS);
        for (int i = 0; i < annots.size(); ++i) {
            AnnotationData data = annotationFromXml(annots.get(i), ids, zoneSurfaces, msm, mpm);
            result.add(data);
            byId.put(data.getId(), data);
        }

        Elements placements = annotations.getChildElements("placement");
        for (int i = 0; i < placements.size(); ++i) {
            Element placement = placements.get(i);
            String id = placement.getAttributeValue("id");
            AnnotationData owner = (id == null) ? null : byId.get(id);
            if (owner == null) {
                throw new IllegalArgumentException("dangling reference: placement for unknown annotation " + id);
            }
            owner.getPlacements().add(placementFromXml(placement));
        }
        return result;
    }

    /**
     * Parses a visual placement from its XML element.
     * @param e placement element
     * @return parsed annotation placement
     */
    private static AnnotationPlacement placementFromXml(Element e) {
        AnnotationPlacement.TabType tab = AnnotationPlacement.TabType.fromXmlValue(e.getAttributeValue("tab"));

        AnnotationPlacement placement = new AnnotationPlacement(
            tab,
            parseDouble(e.getAttributeValue("x"), "placement x"),
            parseDouble(e.getAttributeValue("y"), "placement y"),
            parseDouble(e.getAttributeValue("w"), "placement w"),
            parseDouble(e.getAttributeValue("h"), "placement h"),
            e.getAttributeValue("source")
        );

        placement.setPane(e.getAttributeValue("pane"));
        return placement;
    }

    /**
     * Indexes XML identifiers and records each zone's containing surface.
     * @param parent element whose descendants are indexed
     * @param ids map populated with unique XML identifiers and their elements
     * @param zoneSurfaces map populated with zones and their parent surfaces
     */
    private static void indexIds(Element parent, Map<String, Element> ids, Map<Element, Element> zoneSurfaces) {
        Elements children = parent.getChildElements();
        for (int i = 0; i < children.size(); ++i) {
            Element child = children.get(i);
            String id = child.getAttributeValue("id", XML_NS);
            if (id != null) {
                requireXmlId(id, "xml:id");
                if (ids.put(id, child) != null) {
                    throw new IllegalArgumentException("duplicate xml:id " + id);
                }
            }
            if ("zone".equals(child.getLocalName()) && "surface".equals(parent.getLocalName())) {
                zoneSurfaces.put(child, parent);
            }
            indexIds(child, ids, zoneSurfaces);
        }
    }

    /**
     * Parses one MEI annotation and resolves its links.
     * @param annot MEI annotation element
     * @param ids indexed XML identifiers
     * @param zoneSurfaces map of zones to containing surfaces
     * @param msm predicate checking whether an identifier exists in the MSM
     * @param mpm predicate checking whether an identifier exists in the MPM
     * @return parsed annotation data
     */
    private static AnnotationData annotationFromXml(Element annot, Map<String, Element> ids, Map<Element, Element> zoneSurfaces,
                                                    Predicate<String> msm, Predicate<String> mpm) {
        String id = annot.getAttributeValue("id", XML_NS);
        if (id == null) {
            throw new IllegalArgumentException("annot without xml:id");
        }

        StringBuilder text = new StringBuilder();
        Elements paragraphs = annot.getChildElements("p", MEI_NS);
        for (int i = 0; i < paragraphs.size(); ++i) {
            if (i > 0) text.append('\n');
            text.append(paragraphs.get(i).getValue());
        }

        AnnotationData data = new AnnotationData(text.toString());
        data.setId(id);
        Element title = annot.getFirstChildElement("title", MEI_NS);
        if (title != null) {
            data.setTitle(title.getValue());
        }
        data.setCategory(attributeOrEmpty(annot, "type"));

        Element locus = annot.getFirstChildElement("locus", MEI_NS);
        if (locus != null) {
            data.setPart(locus.getValue());
        }

        readMeasures(annot, data);

        // plist: heterogeneous references in their original order
        for (String token : splitList(annot.getAttributeValue("plist"))) {
            data.getLinks().add(tokenToLink(token, ids, zoneSurfaces, msm, mpm));
        }

        // startid, endid: complete the links if they are not part of the plist
        String startToken = annot.getAttributeValue("startid");
        if (startToken != null) {
            AnnotationLink start = musicLink(startToken, ids, msm, mpm);
            if (!containsLink(data.getLinks(), start)) data.getLinks().add(0, start);
        }
        String endToken = annot.getAttributeValue("endid");
        if (endToken != null) {
            AnnotationLink end = musicLink(endToken, ids, msm, mpm);
            if (!containsLink(data.getLinks(), end)) data.getLinks().add(end);
        }

        readDates(annot, data);
        return data;
    }

    /**
     * Reads measure bounds from an MEI annotation.
     * @param annot MEI annotation element
     * @param data annotation receiving the measure bounds
     */
    private static void readMeasures(Element annot, AnnotationData data) {
        String from = annot.getAttributeValue("tstamp");
        String to = annot.getAttributeValue("tstamp2");
        if (from == null) {
            if (to != null) {
                throw new IllegalArgumentException("tstamp2 without tstamp in annot " + data.getId());
            }
            return;
        }
        data.setMeasureFrom(measureFromAttribute(from));
        if (to != null) {
            data.setMeasureTo(measureFromAttribute(to));
        }
    }

    /**
     * Extracts the measure number from a supported MEI timestamp attribute.
     * @param value MEI measure timestamp
     * @return measure number or unknown marker
     */
    private static String measureFromAttribute(String value) {
        Matcher matcher = MEASURE.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("invalid tstamp '" + value + "', expected '{measure}m+0'");
        }
        return matcher.group(1);
    }

    /**
     * Reads creation and modification timestamps from MEI date elements.
     * @param annot MEI annotation element
     * @param data annotation receiving the timestamps
     */
    private static void readDates(Element annot, AnnotationData data) {
        Long created = null;
        Long updated = null;
        Elements dates = annot.getChildElements("date", MEI_NS);
        for (int i = 0; i < dates.size(); ++i) {
            Element date = dates.get(i);
            String type = date.getAttributeValue("type");
            if (!"created".equals(type) && !"updated".equals(type)) {
                continue;
            }
            String iso = date.getAttributeValue("isodate");
            if (iso == null) {
                throw new IllegalArgumentException("date without isodate in annot " + data.getId());
            }
            try {
                long millis = Instant.parse(iso).toEpochMilli();
                if ("created".equals(type)) created = millis;
                else updated = millis;
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("invalid isodate '" + iso + "'", ex);
            }
        }
        if (created != null) data.setCreatedAt(created);
        if (updated != null) data.setUpdatedAt(updated);
        else if (created != null) data.setUpdatedAt(created);
    }

    /**
     * Resolves a plist reference using its referenced element or external URI.
     * @param token reference token to resolve
     * @param ids indexed XML identifiers
     * @param zoneSurfaces map of zones to containing surfaces
     * @param msm predicate checking whether an identifier exists in the MSM
     * @param mpm predicate checking whether an identifier exists in the MPM
     * @return parsed annotation link
     */
    private static AnnotationLink tokenToLink(String token, Map<String, Element> ids, Map<Element, Element> zoneSurfaces,
                                              Predicate<String> msm, Predicate<String> mpm) {
        if (!token.startsWith("#")) {
            return new AnnotationLink(AnnotationLink.LinkType.SVG, svgUriToTarget(token));
        }
        String id = fragmentOf(token);
        Element element = ids.get(id);
        if (element == null) {
            return new AnnotationLink(musicType(id, msm, mpm), id);
        }
        if (msm.test(id) || mpm.test(id)) {
            throw new IllegalArgumentException("ambiguous reference " + token + ": the id exists in the annotations and in the MSM/MPM");
        }
        switch (element.getLocalName()) {
            case "when":
                return withSource(new AnnotationLink(AnnotationLink.LinkType.TIMESTAMP, whenToTarget(element)), element);
            case "clip":
                return withSource(new AnnotationLink(AnnotationLink.LinkType.TIME_RANGE, clipToTarget(element)), element);
            case "zone":
                return zoneToAreaLink(element, zoneSurfaces.get(element));
            case "annot":
                return new AnnotationLink(AnnotationLink.LinkType.ANNOTATION, id);
            default:
                throw new IllegalArgumentException("unknown local resource " + token + " (" + element.getLocalName() + ")");
        }
    }

    /**
     * Associates a time link with the audio source of its containing recording.
     * @param link time link to update
     * @param timeElement MEI when or clip element
     * @return link with its audio source set when available
     */
    private static AnnotationLink withSource(AnnotationLink link, Element timeElement) {
        Node parent = timeElement.getParent();
        if ((parent instanceof Element) && "recording".equals(((Element) parent).getLocalName())) {
            Element avFile = ((Element) parent).getFirstChildElement("avFile", MEI_NS);
            if (avFile != null) {
                link.setSource(avFile.getAttributeValue("target"));
            }
        }
        return link;
    }

    /**
     * Resolves a startid or endid reference to an MSM or MPM link.
     * @param token local reference token
     * @param ids indexed XML identifiers
     * @param msm predicate checking whether an identifier exists in the MSM
     * @param mpm predicate checking whether an identifier exists in the MPM
     * @return parsed music-element link
     */
    private static AnnotationLink musicLink(String token, Map<String, Element> ids, Predicate<String> msm, Predicate<String> mpm) {
        if (!token.startsWith("#")) {
            throw new IllegalArgumentException("startid/endid must be a local reference: " + token);
        }
        String id = fragmentOf(token);
        if (ids.containsKey(id)) {
            throw new IllegalArgumentException("startid/endid " + token + " does not reference a musical element");
        }
        return new AnnotationLink(musicType(id, msm, mpm), id);
    }

    /**
     * Determines which music document contains an identifier.
     * @param id identifier to resolve
     * @param msm predicate checking whether the identifier exists in the MSM
     * @param mpm predicate checking whether the identifier exists in the MPM
     * @return type of the matching music document
     */
    private static AnnotationLink.LinkType musicType(String id, Predicate<String> msm, Predicate<String> mpm) {
        boolean inMsm = msm.test(id);
        boolean inMpm = mpm.test(id);
        if (inMsm && inMpm) {
            throw new IllegalArgumentException("ambiguous reference #" + id + ": the id exists in the MSM and in the MPM");
        }
        if (inMsm) return AnnotationLink.LinkType.MSM;
        if (inMpm) return AnnotationLink.LinkType.MPM;
        throw new IllegalArgumentException("dangling reference #" + id);
    }

    /**
     * Checks whether a link with the same type and target is already present.
     * @param links links to search
     * @param link link to compare
     * @return true when a matching link exists
     */
    private static boolean containsLink(List<AnnotationLink> links, AnnotationLink link) {
        for (AnnotationLink existing : links) {
            if ((existing.getType() == link.getType()) && existing.getTarget().equals(link.getTarget())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves a local reference token to its indexed XML element.
     * @param token local reference token
     * @param ids indexed XML identifiers
     * @return referenced element
     */
    private static Element localElement(String token, Map<String, Element> ids) {
        if (!token.startsWith("#")) {
            throw new IllegalArgumentException("expected a local reference: " + token);
        }
        Element element = ids.get(fragmentOf(token));
        if (element == null) {
            throw new IllegalArgumentException("dangling reference " + token);
        }
        return element;
    }

    /**
     * Converts a MEI when element to a timestamp target.
     * @param when MEI when element
     * @return timestamp in milliseconds
     */
    private static String whenToTarget(Element when) {
        if (!TIME_TYPE.equals(when.getAttributeValue("abstype"))) {
            throw new IllegalArgumentException("when " + getXmlId(when) + " must have abstype=\"" + TIME_TYPE + "\"");
        }
        String absolute = when.getAttributeValue("absolute");
        if (absolute == null) {
            throw new IllegalArgumentException("when " + getXmlId(when) + " without absolute");
        }
        return Double.toString(smilToMillis(absolute));
    }

    /**
     * Converts a MEI clip element to a time-range target.
     * @param clip MEI clip element
     * @return comma-separated begin and end times in milliseconds
     */
    private static String clipToTarget(Element clip) {
        if (!TIME_TYPE.equals(clip.getAttributeValue("betype"))) {
            throw new IllegalArgumentException("clip " + getXmlId(clip) + " must have betype=\"" + TIME_TYPE + "\"");
        }
        String begin = clip.getAttributeValue("begin");
        String end = clip.getAttributeValue("end");
        if ((begin == null) || (end == null)) {
            throw new IllegalArgumentException("clip " + getXmlId(clip) + " needs begin and end");
        }
        double b = smilToMillis(begin);
        double e = smilToMillis(end);
        if (b >= e) {
            throw new IllegalArgumentException("invalid clip " + getXmlId(clip) + ", begin must be less than end");
        }
        return Double.toString(b) + "," + Double.toString(e);
    }

    /**
     * Converts a MEI zone to a score-area or spectrogram-area link.
     * @param zone MEI zone element
     * @param surface containing surface, or null when the zone is not indexed under a surface
     * @return parsed area link
     */
    private static AnnotationLink zoneToAreaLink(Element zone, Element surface) {
        String[] types = splitList(zone.getAttributeValue("type")).toArray(new String[0]);
        if ((types.length != 1) || !ZONE_REFERENCE.equals(types[0])) {
            throw new IllegalArgumentException("zone " + getXmlId(zone) + " is not an " + ZONE_REFERENCE);
        }
        String surfaceType = surfaceType(zone, surface);
        double[] rect = readRect(zone);
        String coordinates = rect[0] + "," + rect[1] + "," + rect[2] + "," + rect[3];
        if (SURFACE_SCORE_PAGE.equals(surfaceType)) {
            String page = pageOf(surface);
            if (page.isEmpty()) {
                throw new IllegalArgumentException("score page surface of zone " + getXmlId(zone) + " has no graphic target");
            }
            return new AnnotationLink(AnnotationLink.LinkType.SCORE_AREA, coordinates + "," + page);
        }
        if (SURFACE_AUDIO.equals(surfaceType)) {
            return new AnnotationLink(AnnotationLink.LinkType.SPECTROGRAM_AREA, coordinates);
        }
        throw new IllegalArgumentException("zone " + getXmlId(zone) + " cannot be an area reference in a " + surfaceType + " surface");
    }

    /**
     * Gets and validates the type of the surface containing a zone.
     * @param zone MEI zone element
     * @param surface containing surface
     * @return surface type
     */
    private static String surfaceType(Element zone, Element surface) {
        if (surface == null) {
            throw new IllegalArgumentException("zone " + getXmlId(zone) + " is not a direct child of a surface");
        }
        String type = surface.getAttributeValue("type");
        if (type == null) {
            throw new IllegalArgumentException("surface of zone " + getXmlId(zone) + " has no type");
        }
        return type;
    }

    /**
     * Gets the graphic target associated with a surface.
     * @param surface MEI surface element
     * @return graphic target, or an empty string when unavailable
     */
    private static String pageOf(Element surface) {
        Element graphic = surface.getFirstChildElement("graphic", MEI_NS);
        String target = (graphic == null) ? null : graphic.getAttributeValue("target");
        return (target == null) ? "" : target;
    }

    // ---------------------------------------------------------------- coordinates

    /**
     * Writes a relative rectangle as integer coordinates on a MEI zone.
     * @param zone MEI zone element to update
     * @param x relative horizontal position
     * @param y relative vertical position
     * @param width relative width
     * @param height relative height
     */
    private static void writeRect(Element zone, double x, double y, double width, double height) {
        int ulx = toCoordinate(x);
        int uly = toCoordinate(y);
        int lrx = Math.max(ulx, toCoordinate(x + width));
        int lry = Math.max(uly, toCoordinate(y + height));
        zone.addAttribute(new Attribute("ulx", Integer.toString(ulx)));
        zone.addAttribute(new Attribute("uly", Integer.toString(uly)));
        zone.addAttribute(new Attribute("lrx", Integer.toString(lrx)));
        zone.addAttribute(new Attribute("lry", Integer.toString(lry)));
    }

    /**
     * Reads and validates a MEI zone rectangle.
     * @param zone MEI zone element
     * @return relative x, y, width, and height values
     */
    private static double[] readRect(Element zone) {
        int ulx = readCoordinate(zone, "ulx");
        int uly = readCoordinate(zone, "uly");
        int lrx = readCoordinate(zone, "lrx");
        int lry = readCoordinate(zone, "lry");
        if ((lrx < ulx) || (lry < uly)) {
            throw new IllegalArgumentException("zone " + getXmlId(zone) + " has inverted corners");
        }
        return new double[]{fromCoordinate(ulx), fromCoordinate(uly), fromCoordinate(lrx - ulx), fromCoordinate(lry - uly)};
    }

    /**
     * Converts a relative coordinate to a rounded integer within the supported range.
     * @param relative relative coordinate
     * @return clamped integer coordinate
     */
    private static int toCoordinate(double relative) {
        if (Double.isNaN(relative) || Double.isInfinite(relative)) {
            throw new IllegalArgumentException("invalid relative coordinate " + relative);
        }
        return (int) Math.round(Math.max(0.0, Math.min(1.0, relative)) * COORDINATE_RANGE);
    }

    /**
     * Converts an integer coordinate to a relative value.
     * @param coordinate integer coordinate
     * @return relative coordinate
     */
    private static double fromCoordinate(int coordinate) {
        return coordinate / (double) COORDINATE_RANGE;
    }

    /**
     * Reads and validates an integer coordinate from a MEI zone.
     * @param zone MEI zone element
     * @param name coordinate attribute name
     * @return validated integer coordinate
     */
    private static int readCoordinate(Element zone, String name) {
        String value = zone.getAttributeValue(name);
        if (value == null) {
            throw new IllegalArgumentException("zone " + getXmlId(zone) + " without " + name);
        }
        try {
            int coordinate = Integer.parseInt(value);
            if ((coordinate < 0) || (coordinate > COORDINATE_RANGE)) {
                throw new IllegalArgumentException("coordinate " + name + "=" + value + " of zone " + getXmlId(zone) + " is out of range");
            }
            return coordinate;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("invalid coordinate " + name + "=" + value + " in zone " + getXmlId(zone), ex);
        }
    }

    // ---------------------------------------------------------------- time

    /**
     * Parses a non-negative time value in milliseconds.
     * @param value time value to parse
     * @return parsed time in milliseconds
     */
    private static double parseMillis(String value) {
        double ms = parseDouble(value, "time");
        if (ms < 0.0) {
            throw new IllegalArgumentException("negative time " + value);
        }
        return ms;
    }

    /**
     * Formats milliseconds as a SMIL time value.
     * @param ms time in milliseconds
     * @return SMIL time string
     */
    private static String millisToSmil(double ms) {
        return BigDecimal.valueOf(ms).toPlainString() + "ms";
    }

    /**
     * Parses a SMIL time value expressed in milliseconds.
     * @param value SMIL time string
     * @return parsed time in milliseconds
     */
    private static double smilToMillis(String value) {
        Matcher matcher = SMIL_MS.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("invalid smil time '" + value + "', expected '{milliseconds}ms'");
        }
        return Double.parseDouble(matcher.group(1));
    }

    /**
     * Parses a finite decimal value.
     * @param value text to parse
     * @param what description used in parse errors
     * @return parsed finite number
     */
    private static double parseDouble(String value, String what) {
        try {
            double d = Double.parseDouble(value.trim());
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                throw new IllegalArgumentException("invalid " + what + " '" + value + "'");
            }
            return d;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("invalid " + what + " '" + value + "'", ex);
        }
    }

    // ---------------------------------------------------------------- references and URIs

    /**
     * Extracts the fragment from a reference.
     * @param reference reference containing a fragment
     * @return text after the first fragment separator
     */
    private static String fragmentOf(String reference) {
        int index = reference.indexOf('#');
        String fragment = (index < 0) ? "" : reference.substring(index + 1);
        if (fragment.isEmpty()) {
            throw new IllegalArgumentException("reference without fragment: " + reference);
        }
        return fragment;
    }

    /**
     * Converts a file-and-fragment target to an ASCII URI.
     * @param target SVG file path and element identifier
     * @return encoded SVG URI
     */
    private static String svgTargetToUri(String target) {
        int index = target.indexOf('#');
        if ((index <= 0) || (index == target.length() - 1) || (target.indexOf('#', index + 1) >= 0)) {
            throw new IllegalArgumentException("invalid SVG URI '" + target + "', expected 'file.svg#id'");
        }
        String file = target.substring(0, index);
        String fragment = target.substring(index + 1);
        if (!file.toLowerCase().endsWith(".svg") || containsWhitespace(fragment)) {
            throw new IllegalArgumentException("invalid SVG URI '" + target + "', expected 'file.svg#id'");
        }
        try {
            return new URI(null, null, file, fragment).toASCIIString();
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("invalid SVG URI '" + target + "'", ex);
        }
    }

    /**
     * Converts an SVG URI to a file-and-fragment target.
     * @param reference SVG URI to parse
     * @return SVG file path and element identifier
     */
    private static String svgUriToTarget(String reference) {
        try {
            URI uri = new URI(reference);
            String path = uri.getPath();
            String fragment = uri.getFragment();
            if ((uri.getScheme() != null) || (uri.getAuthority() != null) || (path == null) || path.isEmpty()
                    || !path.toLowerCase().endsWith(".svg") || (fragment == null) || fragment.isEmpty()) {
                throw new IllegalArgumentException("invalid SVG URI '" + reference + "', expected 'file.svg#id'");
            }
            return path + "#" + fragment;
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("invalid SVG URI '" + reference + "'", ex);
        }
    }

    /**
     * Checks whether a string contains a whitespace character.
     * @param s string to inspect
     * @return true when whitespace occurs in the string
     */
    private static boolean containsWhitespace(String s) {
        for (int i = 0; i < s.length(); ++i) {
            if (Character.isWhitespace(s.charAt(i))) return true;
        }
        return false;
    }

    /**
     * Splits a whitespace-separated attribute value into tokens.
     * @param value attribute value, or null when absent
     * @return non-empty tokens in their original order
     */
    private static List<String> splitList(String value) {
        List<String> tokens = new ArrayList<>();
        if (value != null) {
            for (String token : value.trim().split("\\s+")) {
                if (!token.isEmpty()) tokens.add(token);
            }
        }
        return tokens;
    }

    // ---------------------------------------------------------------- xml helpers

    /**
     * Creates an element in the MEI namespace.
     * @param name local element name
     * @return new MEI element
     */
    private static Element createMeiElement(String name) {
        return new Element(name, MEI_NS);
    }

    /**
     * Generates a unique identifier with the requested prefix.
     * @param prefix identifier prefix
     * @param usedIds identifiers already used in the document
     * @return newly generated identifier
     */
    private static String newId(String prefix, Set<String> usedIds) {
        String id;
        do {
            id = prefix + "-" + UUID.randomUUID();
        } while (!usedIds.add(id));
        return id;
    }

    /**
     * Sets the XML identifier attribute on an element.
     * @param element element to update
     * @param id identifier value
     */
    private static void setXmlId(Element element, String id) {
        element.addAttribute(new Attribute("xml:id", XML_NS, id));
    }

    /**
     * Gets the XML identifier attribute from an element.
     * @param element element to inspect
     * @return XML identifier, or null when absent
     */
    private static String getXmlId(Element element) {
        return element.getAttributeValue("id", XML_NS);
    }

    /**
     * Validates an identifier against the XML ID syntax used by the converter.
     * @param id identifier to validate
     * @param what identifier role used in error messages
     */
    private static void requireXmlId(String id, String what) {
        if ((id == null) || !XML_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("invalid " + what + " '" + id + "', it must be a valid xml:id");
        }
    }

    /**
     * Gets an attribute value or an empty string when the attribute is absent.
     * @param element element containing the attribute
     * @param name attribute name
     * @return attribute value, or an empty string
     */
    private static String attributeOrEmpty(Element element, String name) {
        String value = element.getAttributeValue(name);
        return (value == null) ? "" : value;
    }
}
