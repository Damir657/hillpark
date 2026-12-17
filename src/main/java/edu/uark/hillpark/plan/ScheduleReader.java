package edu.uark.hillpark.plan;

import edu.uark.hillpark.data.CampusBuilding;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Claude's assistance: reads classes from screenshot text
public final class ScheduleReader {

    // Claude's assistance: record for one class found in the screenshot text
    public record Found(Optional<CampusBuilding> building, Set<DayOfWeek> days, LocalTime start, LocalTime end) { }

    // Claude's assistance: regex for times, days and building codes
    // Reading it left to right. Start hour and minutes (colon or period, since OCR mixes them up), then up to
    // 80 characters of anything that isn't another time (the wrapped cell junk), an optional AM/PM, a dash or
    // "to", then the end time and its optional AM/PM. Groups 1-6 are start h, start m, start a/p, end h, end m, end a/p.
    private static final Pattern TIME_RANGE = Pattern.compile(
            "(\\d{1,2})[:.](\\d{2})(?:(?!\\d{1,2}[:.]\\d{2})[\\s\\S]){0,80}?(?:([AaPp])\\.?\\s?[Mm]\\.?)?\\s*(?:-|–|—|to)\\s*(\\d{1,2})[:.](\\d{2})\\s*(?:([AaPp])\\.?\\s?[Mm]\\.?)?");
    private static final Pattern TWO_LETTER_DAYS = Pattern.compile("\\b(?:Mo|Tu|We|Th|Fr)(?:[\\s,/]*(?:Mo|Tu|We|Th|Fr))*\\b");
    private static final Pattern FULL_DAYS = Pattern.compile("\\b(Mon|Tue|Wed|Thu|Fri)[a-z]*\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LETTER_DAYS = Pattern.compile("\\b(?:Th|M|T|W|R|F)+\\b");
    private static final Pattern CODE_AND_ROOM = Pattern.compile("\\b([A-Z]{2,5})\\s?-?\\s?\\d{1,4}[A-Z]?\\b");
    private static final Pattern CAPS_WORD = Pattern.compile("\\b([A-Z]{2,5})\\b(?!\\s?\\d{4,})");

    private ScheduleReader() { }

    // Claude's assistance: finds each class's times, days and building
    public static List<Found> read(String text, List<CampusBuilding> buildings) {
        Map<String, CampusBuilding> byCode = new HashMap<>();
        for (CampusBuilding b : buildings) if (b.code() != null) byCode.putIfAbsent(b.code().toUpperCase(Locale.US), b);
        // dates ("01/19/2027") are other columns, never days or rooms
        String all = text.replace('\r', '\n').replaceAll("\\d{1,2}/\\d{1,2}/\\d{2,4}", " ");

        List<int[]> ranges = new ArrayList<>();
        Matcher m = TIME_RANGE.matcher(all);
        while (m.find()) ranges.add(new int[]{m.start(), m.end()});

        Map<String, Found> out = new LinkedHashMap<>();   // keyed so the same class read twice is kept once
        for (int r = 0; r < ranges.size(); r++) {
            m = TIME_RANGE.matcher(all);
            if (!m.find(ranges.get(r)[0])) continue;
            Optional<LocalTime[]> times = times(m);
            if (times.isEmpty()) continue;
            // the text between the previous class and this one, and between this one and the next
            String before = all.substring(r == 0 ? 0 : ranges.get(r - 1)[1], ranges.get(r)[0]);
            String after = all.substring(ranges.get(r)[1], r + 1 < ranges.size() ? ranges.get(r + 1)[0] : all.length());
            List<String> beforeLines = lastLines(before, 3);
            List<String> afterLines = firstLines(after, 3);

            // days usually come just before the time ("Tuesday/Thursday | 9:30 AM"), sometimes after it
            Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
            List<String> dayPlaces = new ArrayList<>();
            dayPlaces.add(String.join(" ", beforeLines.subList(Math.max(0, beforeLines.size() - 2), beforeLines.size())));
            dayPlaces.add(afterLines.isEmpty() ? "" : afterLines.get(0));
            dayPlaces.add(String.join(" ", beforeLines));
            dayPlaces.add(String.join(" ", afterLines));
            for (String s : dayPlaces) {
                days = days(s);
                if (!days.isEmpty()) break;
            }
            // the building usually comes just after ("| JBHT 146", sometimes wrapped onto the next line)
            Optional<CampusBuilding> building = Optional.empty();
            for (String s : List.of(String.join(" ", afterLines), beforeLines.isEmpty() ? "" : beforeLines.get(beforeLines.size() - 1))) {
                building = building(s, byCode, buildings);
                if (building.isPresent()) break;
            }
            LocalTime[] t = times.get();
            String key = building.map(CampusBuilding::name).orElse("?") + days + t[0] + t[1];
            out.putIfAbsent(key, new Found(building, days, t[0], t[1]));
        }
        return List.copyOf(out.values());
    }

    // Claude's assistance: last or first few lines of a piece of text
    private static List<String> lastLines(String s, int n) {
        List<String> lines = List.of(s.split("\n", -1));
        return lines.subList(Math.max(0, lines.size() - n), lines.size());
    }

    private static List<String> firstLines(String s, int n) {
        List<String> lines = List.of(s.split("\n", -1));
        return lines.subList(0, Math.min(n, lines.size()));
    }

    // Claude's assistance: reads start and end times
    private static Optional<LocalTime[]> times(Matcher m) {
        try {
            int h1 = Integer.parseInt(m.group(1)), m1 = Integer.parseInt(m.group(2));
            int h2 = Integer.parseInt(m.group(4)), m2 = Integer.parseInt(m.group(5));
            if (h1 > 23 || h2 > 23 || m1 > 59 || m2 > 59) return Optional.empty();
            boolean pm2 = m.group(6) != null ? m.group(6).equalsIgnoreCase("p") : h2 < 7 || h2 == 12;
            LocalTime end = LocalTime.of(h2 > 12 ? h2 : to24(h2, pm2), m2);
            LocalTime start;
            if (h1 > 12) start = LocalTime.of(h1, m1);
            else if (m.group(3) != null) start = LocalTime.of(to24(h1, m.group(3).equalsIgnoreCase("p")), m1);
            else {
                start = LocalTime.of(to24(h1, pm2), m1);
                if (start.isAfter(end)) start = LocalTime.of(to24(h1, false), m1);   // "11:00 - 12:15PM"
            }
            if (!end.isAfter(start) || start.isBefore(LocalTime.of(6, 0)) || end.isAfter(LocalTime.of(22, 30))) return Optional.empty();
            if (java.time.Duration.between(start, end).toMinutes() > 300) return Optional.empty();
            return Optional.of(new LocalTime[]{start, end});
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    // Claude's assistance: 12-hour to 24-hour clock
    private static int to24(int h, boolean pm) {
        return (h % 12) + (pm ? 12 : 0);
    }

    // Claude's assistance: finds days written as "MoWe", "Monday" or "MWF"
    static Set<DayOfWeek> days(String s) {
        EnumSet<DayOfWeek> out = EnumSet.noneOf(DayOfWeek.class);
        Matcher m = TWO_LETTER_DAYS.matcher(s);
        while (m.find()) {
            Matcher d = Pattern.compile("Mo|Tu|We|Th|Fr").matcher(m.group());
            while (d.find()) out.add(day(d.group()));
        }
        if (!out.isEmpty()) return out;
        m = FULL_DAYS.matcher(s);
        while (m.find()) out.add(day(m.group(1)));
        if (!out.isEmpty()) return out;
        m = LETTER_DAYS.matcher(s);
        while (m.find()) {
            Matcher d = Pattern.compile("Th|M|T|W|R|F").matcher(m.group());
            while (d.find()) out.add(day(d.group()));
        }
        return out;
    }

    // AS04; Claude's assistance: one day abbreviation to a DayOfWeek
    private static DayOfWeek day(String token) {
        return switch (token.substring(0, Math.min(2, token.length())).toLowerCase(Locale.US)) {
            case "mo", "m" -> DayOfWeek.MONDAY;
            case "tu", "t" -> DayOfWeek.TUESDAY;
            case "we", "w" -> DayOfWeek.WEDNESDAY;
            case "th", "r" -> DayOfWeek.THURSDAY;
            default -> DayOfWeek.FRIDAY;
        };
    }

    // Claude's assistance: finds the building by code or name
    private static Optional<CampusBuilding> building(String s, Map<String, CampusBuilding> byCode, List<CampusBuilding> all) {
        Matcher m = CODE_AND_ROOM.matcher(s);
        while (m.find()) if (byCode.containsKey(m.group(1))) return Optional.of(byCode.get(m.group(1)));
        m = CAPS_WORD.matcher(s);
        while (m.find()) {
            String w = m.group(1);
            if (w.matches("[MTWRF]+|AM|PM")) continue;   // days and times, not buildings
            if (byCode.containsKey(w)) return Optional.of(byCode.get(w));
        }
        String lower = s.toLowerCase(Locale.US);
        for (CampusBuilding b : all) {
            int paren = b.name().lastIndexOf(" (");
            String base = (paren > 0 ? b.name().substring(0, paren) : b.name()).toLowerCase(Locale.US);
            if (base.length() >= 8 && lower.contains(base)) return Optional.of(b);
        }
        return Optional.empty();
    }
}
