package edu.uark.hillpark.map;

import edu.uark.hillpark.data.BaseMap;
import edu.uark.hillpark.data.CampusData;
import edu.uark.hillpark.data.GeoPoint;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Claude's assistance: Spring service that draws the campus map
@Service
public class BaseMapSvg {

    private final MapProjection projection;
    private final String svg;

    // Claude's assistance: draws the campus map picture once when the app starts
    public BaseMapSvg(CampusData data) {
        BaseMap map = data.baseMap();
        this.projection = new MapProjection(map);
        this.svg = render(map);
    }

    // Claude's assistance: getters for the projection and the finished SVG text
    public MapProjection projection() {
        return projection;
    }

    public String svg() {
        return svg;
    }

    // AS06; Claude's assistance: writes the map as SVG
    private String render(BaseMap map) {
        StringBuilder sb = new StringBuilder(1 << 20);
        double w = projection.width(), h = projection.height();
        sb.append(String.format(Locale.US, "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 %.0f %.0f' width='%.0f' height='%.0f'>", w, h, w, h));
        sb.append("<style>")
                .append(".bg{fill:#f2f1ee}.green{fill:#dcebd2}.pitch{fill:#c8e0b9}.water{fill:#b9d7ec}")
                .append(".bldg{fill:#dedbd5;stroke:#cfcbc3;stroke-width:.6}")
                .append(".foot{fill:none;stroke:#d9d5cc;stroke-width:1.4;stroke-dasharray:3 2}")
                .append(".svc{fill:none;stroke:#fff;stroke-width:3;stroke-linecap:round;stroke-linejoin:round}")
                .append(".minor{fill:none;stroke:#fff;stroke-width:6;stroke-linecap:round;stroke-linejoin:round}")
                .append(".casing{fill:none;stroke:#cbc6bb;stroke-width:12;stroke-linecap:round;stroke-linejoin:round}")
                .append(".major{fill:none;stroke:#fffdf6;stroke-width:9;stroke-linecap:round;stroke-linejoin:round}")
                .append(".lbl{font:italic 15px system-ui,sans-serif;fill:#6b665c;text-anchor:middle;paint-order:stroke;stroke:#f2f1ee;stroke-width:4}")
                .append("</style>");
        sb.append(String.format(Locale.US, "<rect class='bg' width='%.0f' height='%.0f'/>", w, h));
        path(sb, "green", map.green(), true);
        path(sb, "pitch", map.pitches(), true);
        path(sb, "water", map.water(), true);
        path(sb, "foot", ways(map, 5, 6), false);
        path(sb, "bldg", map.buildings(), true);
        path(sb, "svc", ways(map, 4, 4), false);
        path(sb, "minor", ways(map, 3, 3), false);
        List<List<GeoPoint>> major = ways(map, 0, 2);
        path(sb, "casing", major, false);
        path(sb, "major", major, false);
        labels(sb, map);
        sb.append("</svg>");
        return sb.toString();
    }

    // Claude's assistance: roads in a range of road classes
    private static List<List<GeoPoint>> ways(BaseMap map, int minClass, int maxClass) {
        List<List<GeoPoint>> out = new ArrayList<>();
        for (BaseMap.Way way : map.ways()) {
            if (way.roadClass() < minClass || way.roadClass() > maxClass) continue;
            List<GeoPoint> pts = new ArrayList<>(way.nodes().length);
            for (int n : way.nodes()) pts.add(map.node(n));
            out.add(pts);
        }
        return out;
    }

    // Claude's assistance: one SVG path for a set of lines or shapes
    private void path(StringBuilder sb, String cls, List<List<GeoPoint>> lines, boolean closed) {
        sb.append("<path class='").append(cls).append("' d='");
        for (List<GeoPoint> line : lines) {
            if (line.size() < 2) continue;
            for (int i = 0; i < line.size(); i++) {
                sb.append(i == 0 ? 'M' : 'L');
                sb.append(String.format(Locale.US, "%.1f,%.1f", projection.x(line.get(i)), projection.y(line.get(i))));
            }
            if (closed) sb.append('Z');
        }
        sb.append("'/>");
    }

    // Claude's assistance: road labels without overlaps
    private void labels(StringBuilder sb, BaseMap map) {
        Map<String, List<GeoPoint>> longest = new LinkedHashMap<>();
        Map<String, Double> total = new LinkedHashMap<>();
        for (BaseMap.Way way : map.ways()) {
            if (way.roadClass() > 2 || way.name().isBlank()) continue;
            List<GeoPoint> pts = new ArrayList<>();
            for (int n : way.nodes()) pts.add(map.node(n));
            double len = length(pts);
            total.merge(way.name(), len, Double::sum);
            List<GeoPoint> cur = longest.get(way.name());
            if (cur == null || length(cur) < len) longest.put(way.name(), pts);
        }
        List<String> names = new ArrayList<>(longest.keySet());
        names.sort(Comparator.comparingDouble(total::get).reversed());
        List<double[]> placed = new ArrayList<>();
        int count = 0;
        for (String name : names) {
            List<GeoPoint> pts = longest.get(name);
            GeoPoint mid = pts.get(pts.size() / 2);
            double x = projection.x(mid), y = projection.y(mid) - 8;
            String text = abbreviate(name);
            double half = text.length() * 4.5;
            double[] box = {x - half, y - 12, x + half, y + 6};
            if (placed.stream().anyMatch(b -> box[0] < b[2] && box[2] > b[0] && box[1] < b[3] && box[3] > b[1])) continue;
            placed.add(box);
            sb.append(String.format(Locale.US, "<text class='lbl' x='%.0f' y='%.0f'>%s</text>", x, y, escape(text)));
            if (++count >= 18) break;
        }
    }

    // Claude's assistance: length of a line in meters
    private static double length(List<GeoPoint> pts) {
        double s = 0;
        for (int i = 1; i < pts.size(); i++) s += pts.get(i - 1).metersTo(pts.get(i));
        return s;
    }

    // Claude's assistance: shortens road names (Street -> St, etc.)
    static String abbreviate(String s) {
        return s.replace("Martin Luther King Junior", "MLK").replace("Martin Luther King Jr.", "MLK")
                .replaceAll("\\bWest\\b", "W").replaceAll("\\bEast\\b", "E").replaceAll("\\bNorth\\b", "N").replaceAll("\\bSouth\\b", "S")
                .replaceAll("\\bStreet\\b", "St").replaceAll("\\bAvenue\\b", "Ave").replaceAll("\\bBoulevard\\b", "Blvd")
                .replaceAll("\\bRoad\\b", "Rd").replaceAll("\\bDrive\\b", "Dr");
    }

    // Claude's assistance: escapes characters that would break the SVG
    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;");
    }
}
