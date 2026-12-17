package edu.uark.hillpark.space;

import edu.uark.hillpark.occupancy.ObservedOccupancy;
import edu.uark.hillpark.occupancy.ParkingExcelReader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

// Claude's assistance: Spring service that estimates how full a lot will be
@Service
public class FillRisk {

    // Claude's assistance: enum of fullness levels
    public enum Level {
        ROOM("Room likely", 0), FILLING("Filling up", 3), FULL("Likely full", 8);

        private final String label;
        private final double penaltyMinutes;

        Level(String label, double penaltyMinutes) {
            this.label = label;
            this.penaltyMinutes = penaltyMinutes;
        }

        public String label() { return label; }

        public double penaltyMinutes() { return penaltyMinutes; }
    }

    // Claude's assistance: whether the reading came from real counts or the model
    public enum Source { OBSERVED, MODEL }

    // Claude's assistance: record for a fullness reading
    public record Reading(double share, Level level, Source source) {
        public boolean observed() { return source == Source.OBSERVED; }
    }

    // Claude's assistance: assumed hourly usage pattern
    private static final double[] WEEKDAY_SHAPE = {
            0, 0, 0, 0, 0, 0, 0.10, 0.35,   // 0–7
            0.65, 0.88, 1.0, 1.0, 0.97, 0.95, 0.85, 0.70, // 8–15
            0.50, 0.35, 0.20, 0.10, 0.05, 0.03, 0, 0};     // 16–23

    private final double[] shape = WEEKDAY_SHAPE.clone();
    private final Map<String, Double> peakUse = new HashMap<>();
    private final ObservedOccupancy observed;

    // Claude's assistance: loads peak use and fits the daily pattern
    public FillRisk(ObservedOccupancy observed) {
        this.observed = observed;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new ClassPathResource("data/lot_peak_use.csv").getInputStream(), StandardCharsets.UTF_8))) {
            r.readLine();
            String line;
            while ((line = r.readLine()) != null) {
                String[] f = line.split(",");
                peakUse.put(f[0], Double.parseDouble(f[3]));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't load lot_peak_use.csv", e);
        }
        fitShape();
    }

    // Claude's assistance: fits the daily pattern to the counts
    private void fitShape() {
        int hours = ParkingExcelReader.HOURS.size();
        double[] col = new double[hours];
        for (int i = 0; i < hours; i++) {
            double sum = 0;
            int n = 0;
            for (ObservedOccupancy.CountedLot c : observed.countedLots()) {
                double v = observed.meanShare(c.id(), null, i);
                if (!Double.isNaN(v)) {
                    sum += v;
                    n++;
                }
            }
            col[i] = n == 0 ? Double.NaN : sum / n;
        }
        double peak = Arrays.stream(col).filter(v -> !Double.isNaN(v)).max().orElse(0);
        if (peak <= 0) return;   // no counts: keep the assumed pattern
        int first = ParkingExcelReader.FIRST_HOUR;
        for (int h = first; h <= first + hours; h++) {
            double before = h - first - 1 >= 0 ? col[h - first - 1] : Double.NaN;   // column centred at h - 0:30
            double after = h - first < hours ? col[h - first] : Double.NaN;          // column centred at h + 0:30
            double v = Double.isNaN(before) ? after : Double.isNaN(after) ? before : (before + after) / 2;
            if (!Double.isNaN(v)) shape[h] = v / peak;
        }
    }

    // Claude's assistance: real counts, else the estimate
    public Optional<Reading> reading(String lotId, DayOfWeek day, LocalTime time) {
        Optional<Double> seen = observed.share(lotId, day, time);
        if (seen.isPresent()) return Optional.of(new Reading(seen.get(), levelOf(seen.get()), Source.OBSERVED));
        return modelShare(lotId, time, day.getValue() <= 5).map(m -> new Reading(m, levelOf(m), Source.MODEL));
    }

    // Claude's assistance: estimated share in use at a time
    public Optional<Double> modelShare(String lotId, LocalTime time, boolean weekday) {
        Double peak = peakUse.get(lotId);
        if (peak == null) return Optional.empty();
        if (!weekday) return Optional.of(peak * 0.15);
        double h = time.getHour() + time.getMinute() / 60.0;
        int lo = (int) Math.floor(h);
        double frac = h - lo;
        double s = shape[lo] * (1 - frac) + shape[Math.min(23, lo + 1)] * frac;
        return Optional.of(Math.min(1.0, peak * s));
    }

    public ObservedOccupancy observed() {
        return observed;
    }

    // Claude's assistance: 95%+ is full, 80%+ is filling up
    static Level levelOf(double share) {
        return share >= 0.95 ? Level.FULL : share >= 0.80 ? Level.FILLING : Level.ROOM;
    }
}
