package edu.uark.hillpark.plan;

import edu.uark.hillpark.data.CampusBuilding;
import edu.uark.hillpark.data.CampusData;
import edu.uark.hillpark.data.ParkingLot;
import edu.uark.hillpark.drive.DriveRouter;
import edu.uark.hillpark.drive.Origin;
import edu.uark.hillpark.optimize.LotCountOptimizer;
import edu.uark.hillpark.permit.PermitChoice;
import edu.uark.hillpark.permit.PermitRules;
import edu.uark.hillpark.space.FillRisk;
import edu.uark.hillpark.traffic.TrafficForecast;
import edu.uark.hillpark.traffic.TrafficPoint;
import edu.uark.hillpark.traffic.TrafficProfile;
import edu.uark.hillpark.transit.ParkAndRide;
import edu.uark.hillpark.transit.TransitPlanner;
import edu.uark.hillpark.walk.WalkRouter;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

// Claude's assistance: Spring service that ranks lots
@Service
public class Recommender {

    // Claude's assistance: lots kept per day and max lots per week
    public static final int KEEP_PER_DAY = 6;
    public static final int MAX_LOTS_PER_WEEK = 3;
    // AS06
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US);

    private final CampusData data;
    private final WalkRouter router;
    private final TrafficProfile traffic;
    private final DriveRouter drive;
    private final FillRisk fill;
    private final TransitPlanner transit;

    public Recommender(CampusData data, WalkRouter router, TrafficProfile traffic, DriveRouter drive, FillRisk fill, TransitPlanner transit) {
        this.data = data;
        this.router = router;
        this.traffic = traffic;
        this.drive = drive;
        this.fill = fill;
        this.transit = transit;
    }

    // Claude's assistance: every lot the permit can use, with the reason
    public Map<ParkingLot, PermitRules.Decision> allowedLots(PermitChoice permit) {
        Map<ParkingLot, PermitRules.Decision> out = new LinkedHashMap<>();
        for (ParkingLot lot : data.lots()) PermitRules.check(lot, permit).ifPresent(d -> out.put(lot, d));
        return out;
    }

    // Claude's assistance: plans each class day, then builds whole-week options
    public WeekPlan recommend(PermitChoice permit, List<ClassMeeting> meetings, Preferences prefs) {
        Map<ParkingLot, PermitRules.Decision> allowed = allowedLots(permit);
        List<DayPlan> days = new ArrayList<>();
        Map<DayOfWeek, Map<ParkingLot, Suggestion>> scored = new LinkedHashMap<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            List<ClassMeeting> today = meetings.stream().filter(m -> m.meetsOn(day))
                    .sorted(Comparator.comparing(ClassMeeting::start)).toList();
            if (today.isEmpty()) continue;
            Map<ParkingLot, Suggestion> all = new LinkedHashMap<>();
            days.add(planDay(day, today, allowed, prefs, all));
            scored.put(day, all);
        }
        return new WeekPlan(days, weekOptions(scored));
    }

    // Claude's assistance: ranks lots for one day, adds bus option
    private DayPlan planDay(DayOfWeek day, List<ClassMeeting> today, Map<ParkingLot, PermitRules.Decision> allowed, Preferences prefs,
                            Map<ParkingLot, Suggestion> all) {
        ClassMeeting first = today.get(0);
        ClassMeeting last = today.stream().max(Comparator.comparing(ClassMeeting::end)).orElseThrow();
        List<Suggestion> ranked = new ArrayList<>();
        for (Map.Entry<ParkingLot, PermitRules.Decision> e : allowed.entrySet()) {
            score(e.getKey(), e.getValue(), first, last, day, prefs).ifPresent(s -> {
                ranked.add(s);
                all.put(s.lot(), s);
            });
        }
        // AS06
        ranked.sort(Comparator.comparingDouble(Suggestion::score));
        List<Suggestion> top = List.copyOf(ranked.subList(0, Math.min(KEEP_PER_DAY, ranked.size())));
        LocalTime arrive = top.isEmpty() ? first.start().minusMinutes(prefs.arriveEarlyMin()) : top.get(0).parkAt();
        boolean lot500 = allowed.keySet().stream().anyMatch(l -> l.id().equals(TransitPlanner.LOT_ID));
        Optional<BusOption> bus = !lot500 ? Optional.empty()
                : transit.plan(day, first, last, prefs).map(trip -> busOption(trip, top, day, prefs));
        return new DayPlan(day, today, arrive, last.end(), top, bus);
    }

    // Claude's assistance: best 1, 2 and 3 lot weeks from the optimizer
    List<WeekOption> weekOptions(Map<DayOfWeek, Map<ParkingLot, Suggestion>> scored) {
        List<DayOfWeek> dayList = scored.entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(Map.Entry::getKey).toList();
        if (dayList.isEmpty()) return List.of();
        List<ParkingLot> lots = scored.values().stream().flatMap(m -> m.keySet().stream()).distinct().toList();
        double[][] cost = new double[dayList.size()][lots.size()];
        for (int d = 0; d < dayList.size(); d++) {
            Map<ParkingLot, Suggestion> day = scored.get(dayList.get(d));
            for (int l = 0; l < lots.size(); l++) {
                Suggestion s = day.get(lots.get(l));
                cost[d][l] = s == null ? Double.POSITIVE_INFINITY : s.score();
            }
        }
        List<WeekOption> out = new ArrayList<>();
        for (int k = 1; k <= Math.min(MAX_LOTS_PER_WEEK, dayList.size()); k++) {
            LotCountOptimizer.Result r = LotCountOptimizer.solve(cost, k);
            if (!r.solved()) break;
            Map<DayOfWeek, Suggestion> byDay = new java.util.EnumMap<>(DayOfWeek.class);
            List<ParkingLot> used = new ArrayList<>();
            for (int d = 0; d < dayList.size(); d++) {
                ParkingLot lot = lots.get(r.lotForDay()[d]);
                byDay.put(dayList.get(d), scored.get(dayList.get(d)).get(lot));
                if (!used.contains(lot)) used.add(lot);
            }
            out.add(new WeekOption(k, List.copyOf(used), java.util.Collections.unmodifiableMap(byDay), r.objective(), r.solver(), r.status(), r.millis()));
        }
        return List.copyOf(out);
    }

    // Claude's assistance: scores one lot (walk + drive + traffic + fullness)
    Optional<Suggestion> score(ParkingLot lot, PermitRules.Decision access, ClassMeeting first, ClassMeeting last,
                               DayOfWeek day, Preferences prefs) {
        TrafficForecast forecast = traffic.forecast(prefs.trafficModel());
        CampusBuilding to = first.building();
        CampusBuilding from = last.building();
        double toM = router.meters(lot, to);
        double backM = router.meters(lot, from);
        if (Double.isInfinite(toM) || Double.isInfinite(backM)) return Optional.empty();
        double pace = prefs.pace().metersPerMinute();
        double walkMin = (toM + backM) / pace;

        LocalTime parkAt = first.start().minusMinutes(prefs.arriveEarlyMin() + Math.round(toM / pace));
        LocalTime backAt = last.end().plusMinutes(Math.round(backM / pace));
        TrafficPoint road = traffic.nearest(lot.center());

        // driving: the whole trip from the entry road if we know it, else the approach road's delay
        Optional<Suggestion.Drive> trip = drive(lot, prefs, day, parkAt, backAt);
        if (prefs.origin().isKnown() && trip.isEmpty()) return Optional.empty();   // can't drive there from that road
        double arriveDelay, leaveDelay, driveFree;
        if (trip.isPresent()) {
            Suggestion.Drive d = trip.get();
            arriveDelay = Math.max(0, d.inMinutes() - d.inFreeMinutes());
            leaveDelay = Math.max(0, d.outMinutes() - d.outFreeMinutes());
            driveFree = d.inFreeMinutes() + d.outFreeMinutes();
        } else {
            arriveDelay = forecast.delaySeconds(road, day, TrafficProfile.slotOf(parkAt)) / 60.0;
            leaveDelay = forecast.delaySeconds(road, day, TrafficProfile.slotOf(backAt)) / 60.0;
            driveFree = 0;
        }

        // fullness when they arrive: observed counts where Transit & Parking has them, else the model estimate
        Optional<FillRisk.Reading> reading = fill.reading(lot.id(), day, parkAt);
        double fillPenalty = prefs.avoidFull() ? reading.map(r -> r.level().penaltyMinutes()).orElse(FillRisk.Level.FILLING.penaltyMinutes()) : 0;

        double score = walkMin + driveFree + prefs.priority().trafficWeight() * (arriveDelay + leaveDelay) + fillPenalty;

        // CD09 / AS07; Claude's assistance: the "Why this lot?" lines shown to the user
        List<String> reasons = new ArrayList<>();
        reasons.add(String.format(Locale.US, "Score %.1f min = %.1f walking%s + %.1f traffic + %.1f fullness (lower is better)",
                score, walkMin, driveFree > 0 ? String.format(Locale.US, " + %.1f driving", driveFree) : "",
                prefs.priority().trafficWeight() * (arriveDelay + leaveDelay), fillPenalty));
        reasons.add(String.format(Locale.US, "%s walk to %s (%s)", minutes(toM / pace), shortName(to), meters(toM)));
        if (!from.equals(to)) reasons.add(String.format(Locale.US, "%s walk back from %s (%s)", minutes(backM / pace), shortName(from), meters(backM)));
        reasons.add(trip.map(d -> driveReason(d, parkAt, backAt)).orElseGet(() -> trafficReason(road, arriveDelay, parkAt, leaveDelay, backAt)));
        reasons.add(fillReason(reading, parkAt, day, prefs.avoidFull()));
        reasons.add(access.why());
        reasons.add(lot.stallsOfficial() ? String.format(Locale.US, "%,d spaces", lot.stalls())
                : String.format(Locale.US, "About %,d stalls (estimated from the lot's size)", lot.stalls()));
        return Optional.of(new Suggestion(lot, access, toM, backM, walkMin, parkAt, backAt, road, arriveDelay, leaveDelay,
                trip, reading, score, List.copyOf(reasons)));
    }

    // Claude's assistance: drive minutes in and out with traffic
    private Optional<Suggestion.Drive> drive(ParkingLot lot, Preferences prefs, DayOfWeek day, LocalTime parkAt, LocalTime backAt) {
        Origin origin = prefs.origin();
        if (!origin.isKnown()) return Optional.empty();
        TrafficForecast forecast = traffic.forecast(prefs.trafficModel());
        DriveRouter.Leg in = drive.leg(origin, lot, day, TrafficProfile.slotOf(parkAt.minusMinutes(5)), true, forecast);
        DriveRouter.Leg out = drive.leg(origin, lot, day, TrafficProfile.slotOf(backAt.plusMinutes(5)), false, forecast);
        if (!Double.isFinite(in.minutes()) || !Double.isFinite(out.minutes())) return Optional.empty();
        return Optional.of(new Suggestion.Drive(origin, in.minutes(), in.freeFlowMinutes(), out.minutes(), out.freeFlowMinutes()));
    }

    // Claude's assistance: compares the bus to the best lot
    private BusOption busOption(ParkAndRide trip, List<Suggestion> top, DayOfWeek day, Preferences prefs) {
        ParkingLot lot = trip.lot();
        Optional<Suggestion.Drive> d = drive(lot, prefs, day, trip.beAtLot(), trip.backAtLot());
        double in = d.map(Suggestion.Drive::inMinutes).orElse(0.0);
        double out = d.map(Suggestion.Drive::outMinutes).orElse(0.0);
        double morning = 0, evening = 0;
        boolean counted = d.isPresent();
        if (!top.isEmpty()) {
            Suggestion best = top.get(0);
            counted = counted && best.drive().isPresent();
            double bestIn = counted ? best.driveInMinutes() : 0, bestOut = counted ? best.driveOutMinutes() : 0;
            double busIn = counted ? in : 0, busOut = counted ? out : 0;
            // set-off time = time parked − drive minutes; positive cost = the bus needs you to leave earlier
            morning = minutesBetween(trip.beAtLot(), best.parkAt()) + busIn - bestIn;
            evening = minutesBetween(best.backAtCar(), trip.backAtLot()) + busOut - bestOut;
        }
        return new BusOption(trip, fill.reading(lot.id(), day, trip.beAtLot()), in, out, morning, evening, counted);
    }

    // Claude's assistance: minutes from one time to another
    private static double minutesBetween(LocalTime a, LocalTime b) {
        return Duration.between(a, b).toSeconds() / 60.0;
    }

    // Claude's assistance: text for the traffic when you arrive and leave
    private static String trafficReason(TrafficPoint road, double arriveDelay, LocalTime arrive, double leaveDelay, LocalTime leave) {
        String a = arriveDelay < 0.25 ? "moving freely" : String.format(Locale.US, "about %.1f min slower than free flow", arriveDelay);
        String l = leaveDelay < 0.25 ? "moving freely" : String.format(Locale.US, "about %.1f min slower", leaveDelay);
        return String.format(Locale.US, "%s: %s when you arrive (%s); %s when you leave (%s)",
                road.shortName(), a, clock(arrive), l, clock(leave));
    }

    // Claude's assistance: text for the drive in and out
    private static String driveReason(Suggestion.Drive d, LocalTime arrive, LocalTime leave) {
        return String.format(Locale.US, "%s drive in from %s, arriving %s (%s); %s back out at %s (%s)",
                minutes(d.inMinutes()), d.origin().road(), clock(arrive), delayPhrase(d.inMinutes() - d.inFreeMinutes()),
                minutes(d.outMinutes()), clock(leave), delayPhrase(d.outMinutes() - d.outFreeMinutes()));
    }

    // Claude's assistance: "roads clear" or how many minutes of traffic
    private static String delayPhrase(double delay) {
        return delay < 0.25 ? "roads clear" : String.format(Locale.US, "%.1f min of it traffic", delay);
    }

    // Claude's assistance: text for how full the lot will be
    private static String fillReason(Optional<FillRisk.Reading> reading, LocalTime at, DayOfWeek day, boolean counted) {
        if (reading.isEmpty()) return "No data on how full this lot gets (it isn't in Transit & Parking's counts or the INEG 26103 parking project's model)"
                + (counted ? String.format(Locale.US, "; counted as %.0f extra min, the same as a lot that's filling up", FillRisk.Level.FILLING.penaltyMinutes()) : "");
        FillRisk.Reading r = reading.get();
        // AS04
        String what = switch (r.level()) {
            case FULL -> "likely full";
            case FILLING -> "filling up";
            case ROOM -> "likely to have room";
        };
        String cost = counted && r.level().penaltyMinutes() > 0
                ? String.format(Locale.US, "; counted as %.0f extra min", r.level().penaltyMinutes()) : "";
        if (r.observed()) {
            return String.format(Locale.US, "Observed: %s at %s on an average %s (about %.0f%% of spaces in use in Transit & Parking's hourly counts)%s",
                    what, clock(at), day.getDisplayName(TextStyle.FULL, Locale.US), r.share() * 100, cost);
        }
        String when = day.getValue() <= 5 ? "a typical weekday" : "a weekend";
        return String.format(Locale.US, "Estimate: %s at %s on %s (about %.0f%% of stalls in use; no counts for this lot, so this is the INEG 26103 parking project's model)%s",
                what, clock(at), when, r.share() * 100, cost);
    }

    // ---------------------------------------------------------------- text helpers

    // Claude's assistance: formats minutes, meters and clock times for display
    public static String minutes(double min) {
        long m = Math.max(1, Math.round(min));
        return m + " min";
    }

    public static String meters(double m) {
        return m >= 1000 ? String.format(Locale.US, "%.1f km", m / 1000) : String.format(Locale.US, "%d m", Math.round(m / 10.0) * 10);
    }

    public static String clock(LocalTime t) {
        return CLOCK.format(t).toLowerCase(Locale.US);
    }

    // Claude's assistance: the building code, or a shortened name
    public static String shortName(CampusBuilding b) {
        if (b.code() != null) return b.code();
        String n = b.name();
        return n.length() <= 28 ? n : n.substring(0, 26).trim() + "…";
    }
}
