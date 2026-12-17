package edu.uark.hillpark.map;

import edu.uark.hillpark.data.CampusBuilding;
import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.data.ParkingLot;
import edu.uark.hillpark.plan.ClassMeeting;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// Claude's assistance: draws lots and routes on top of the map
public final class OverlaySvg {

    private final MapProjection p;

    // Claude's assistance: viewBox = which part of the map to show
    public record View(String markup, double x, double y, double width, double height) {
        public String viewBox() {
            return String.format(Locale.US, "%.0f %.0f %.0f %.0f", x, y, width, height);
        }
    }

    // Claude's assistance: records for lines and markers
    public record Line(List<GeoPoint> points, String cls, String color) { }

    public record Marker(GeoPoint at, String label, String cls, boolean labelLeft) { }

    public OverlaySvg(MapProjection projection) {
        this.p = projection;
    }

    // Claude's assistance: all lots, zoomed to fit
    public View overview(List<ParkingLot> lots, Set<String> allowedIds) {
        StringBuilder sb = new StringBuilder();
        double font = 26;
        lotsLayer(sb, lots, allowedIds, List.of(), null, font);
        return frame(sb.toString(), lots.stream().filter(l -> p.contains(l.center())).map(ParkingLot::center).toList(), 0.04, 0);
    }

    // Claude's assistance: one day's map: lots, the walk there and the walk back
    public View day(List<ParkingLot> lots, Set<String> allowedIds, List<ClassMeeting> meetings, List<ParkingLot> picks,
                    int selected, List<GeoPoint> routeTo, List<GeoPoint> routeBack) {
        List<Line> lines = new ArrayList<>();
        if (routeTo != null) lines.add(new Line(routeTo, "hp-route", null));
        if (routeBack != null) lines.add(new Line(routeBack, "hp-route hp-route-back", null));
        return dayWith(lots, allowedIds, meetings, picks, selected, lines, List.of());
    }

    // Claude's assistance: draws one day's map with markers
    public View dayWith(List<ParkingLot> lots, Set<String> allowedIds, List<ClassMeeting> meetings, List<ParkingLot> picks,
                        int selected, List<Line> lines, List<Marker> markers) {
        List<GeoPoint> focus = new ArrayList<>();
        meetings.forEach(m -> focus.add(m.building().location()));
        picks.stream().limit(3).forEach(l -> focus.add(l.center()));
        if (selected >= 0 && selected < picks.size()) focus.add(picks.get(selected).center());
        markers.forEach(m -> focus.add(m.at()));
        View framed = frame("", focus, markers.isEmpty() ? 0.28 : 0.12, 650);
        double font = Math.max(9, framed.width() / 58);

        StringBuilder sb = new StringBuilder();
        List<String> pickIds = picks.stream().map(ParkingLot::id).toList();
        String selectedId = selected >= 0 && selected < picks.size() ? picks.get(selected).id() : null;
        lotsLayer(sb, lots, allowedIds, pickIds, selectedId, font);
        for (Line line : lines) polyline(sb, line.points(), line.cls(), line.color(), font);
        for (Marker m : markers) {
            double x = p.x(m.at()), y = p.y(m.at());
            sb.append(String.format(Locale.US, "<g class='%s'><circle cx='%.1f' cy='%.1f' r='%.1f'/>"
                            + "<text x='%.1f' y='%.1f' style='font-size:%.1fpx;stroke-width:%.1fpx;text-anchor:%s'>%s</text></g>",
                    m.cls(), x, y, font * 0.42, m.labelLeft() ? x - font * 0.7 : x + font * 0.7, y + font * 0.3, font * 0.78, font * 0.28,
                    m.labelLeft() ? "end" : "start", BaseMapSvg.escape(m.label())));
        }

        // class buildings, numbered in time order (a building visited twice keeps its first number)
        // Claude's assistance: numbers each class building
        Set<String> seen = new LinkedHashSet<>();
        int n = 0;
        for (ClassMeeting m : meetings) {
            CampusBuilding b = m.building();
            if (!seen.add(b.name())) continue;
            n++;
            double x = p.x(b.location()), y = p.y(b.location());
            sb.append(String.format(Locale.US, "<g class='hp-bldg'><rect x='%.1f' y='%.1f' width='%.1f' height='%.1f' rx='%.1f'/>"
                            + "<text class='hp-bldg-n' x='%.1f' y='%.1f' style='font-size:%.1fpx'>%d</text>"
                            + "<text class='hp-bldg-l' x='%.1f' y='%.1f' style='font-size:%.1fpx;stroke-width:%.1fpx'>%s</text></g>",
                    x - font * 0.8, y - font * 0.8, font * 1.6, font * 1.6, font * 0.35, x, y + font * 0.36, font * 0.95, n,
                    x, y - font * 1.15, font * 0.95, font * 0.3, BaseMapSvg.escape(label(b))));
        }
        // ranked picks: numbered badges, nudged apart when neighboring lots would stack them
        // Claude's assistance: nudges lot badges sideways so they don't overlap
        List<double[]> spots = new ArrayList<>();
        for (int i = 0; i < picks.size(); i++) {
            double x = p.x(picks.get(i).center()), y = p.y(picks.get(i).center());
            for (int tries = 0; tries < 6; tries++) {
                final double fx = x, fy = y;
                if (spots.stream().noneMatch(s -> Math.hypot(s[0] - fx, s[1] - fy) < font * 1.9)) break;
                x += font * 1.9;
            }
            spots.add(new double[]{x, y});
        }
        for (int i = picks.size() - 1; i >= 0; i--) {
            if (!markers.isEmpty()) break; // a bus view has stops instead of ranked lots
            if (i >= 3 && i != selected) continue;
            ParkingLot lot = picks.get(i);
            double x = spots.get(i)[0], y = spots.get(i)[1];
            boolean sel = i == selected;
            sb.append(String.format(Locale.US, "<g class='hp-badge%s' data-lot='%s'><circle cx='%.1f' cy='%.1f' r='%.1f'/>"
                            + "<text x='%.1f' y='%.1f' style='font-size:%.1fpx'>%d</text></g>",
                    sel ? " is-sel" : "", lot.id(), x, y, font * (sel ? 1.05 : 0.85), x, y + font * 0.34, font * 0.95, i + 1));
        }
        return new View(sb.toString(), framed.x(), framed.y(), framed.width(), framed.height());
    }

    // Claude's assistance: draws lot outlines by color
    private void lotsLayer(StringBuilder sb, List<ParkingLot> lots, Set<String> allowedIds, List<String> pickIds, String selectedId, double font) {
        for (ParkingLot lot : lots) {
            if (!p.contains(lot.center())) continue;
            String cls = lot.id().equals(selectedId) ? "hp-lot is-sel" : pickIds.contains(lot.id()) ? "hp-lot is-pick"
                    : allowedIds.contains(lot.id()) ? "hp-lot is-ok" : "hp-lot is-no";
            if (lot.isGarage()) cls += " is-garage";
            sb.append("<path class='").append(cls).append("' data-lot='").append(lot.id()).append("' d='");
            for (List<GeoPoint> ring : lot.outline()) {
                for (int i = 0; i < ring.size(); i++) {
                    sb.append(i == 0 ? 'M' : 'L').append(String.format(Locale.US, "%.1f,%.1f", p.x(ring.get(i)), p.y(ring.get(i))));
                }
                sb.append('Z');
            }
            sb.append("'><title>").append(BaseMapSvg.escape(lot.name())).append("</title></path>");
        }
    }

    // Claude's assistance: draws a route line
    private void polyline(StringBuilder sb, List<GeoPoint> pts, String cls, String color, double font) {
        String stroke = color != null && color.matches("[0-9A-Fa-f]{6}") ? ";stroke:#" + color : "";
        sb.append("<polyline class='").append(cls).append("' style='stroke-width:").append(String.format(Locale.US, "%.1f", font * 0.32)).append("px")
                .append(stroke).append("' points='");
        for (GeoPoint g : pts) sb.append(String.format(Locale.US, "%.1f,%.1f ", p.x(g), p.y(g)));
        sb.append("'/>");
    }

    // Claude's assistance: zooms to fit the points
    private View frame(String markup, List<GeoPoint> pts, double padShare, double minSize) {
        if (pts.isEmpty()) return new View(markup, 0, 0, p.width(), p.height());
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (GeoPoint g : pts) {
            minX = Math.min(minX, p.x(g)); maxX = Math.max(maxX, p.x(g));
            minY = Math.min(minY, p.y(g)); maxY = Math.max(maxY, p.y(g));
        }
        double w = Math.max(minSize, maxX - minX), h = Math.max(minSize, maxY - minY);
        double cx = (minX + maxX) / 2, cy = (minY + maxY) / 2;
        // keep a 16:10 frame, matching the map box, so the view doesn't jump around
        double width = Math.max(w, h * 16 / 10) * (1 + 2 * padShare);
        double height = width * 10 / 16;
        double x = Math.max(0, Math.min(p.width() - width, cx - width / 2));
        double y = Math.max(0, Math.min(p.height() - height, cy - height / 2));
        return new View(markup, x, y, Math.min(width, p.width()), Math.min(height, p.height()));
    }

    // Claude's assistance: building code, or a shortened name
    private static String label(CampusBuilding b) {
        if (b.code() != null) return b.code();
        String n = b.name();
        return n.length() <= 22 ? n : n.substring(0, 20).trim() + "…";
    }
}
