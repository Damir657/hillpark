package edu.uark.hillpark.optimize;

import edu.uark.hillpark.data.CampusData;
import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.data.ParkingLot;
import edu.uark.hillpark.occupancy.ObservedOccupancy;
import edu.uark.hillpark.occupancy.ObservedOccupancy.CountedLot;
import edu.uark.hillpark.optimize.OverflowRebalancer.LotLoad;
import edu.uark.hillpark.walk.WalkRouter;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;

// Claude's assistance: Spring service that runs the overflow model
@Service
public class OverflowPlanner {

    // Claude's assistance: record for lot loads and the result
    public record Plan(List<LotLoad> lots, OverflowRebalancer.Result result) { }

    private final List<CountedLot> counted;
    private final List<String> names = new ArrayList<>();
    private final ObservedOccupancy occupancy;
    private final double[][] meters;

    // Claude's assistance: walking meters between every pair of lots
    public OverflowPlanner(ObservedOccupancy occupancy, CampusData data, WalkRouter router) {
        this.occupancy = occupancy;
        this.counted = List.copyOf(occupancy.countedLots());
        List<GeoPoint> where = new ArrayList<>();
        for (CountedLot c : counted) {
            var lot = data.lot(c.id());
            names.add(lot.map(ParkingLot::name).orElse("Lot " + c.workbookName()));
            where.add(lot.map(ParkingLot::center).orElse(c.location()));
        }
        int n = counted.size();
        meters = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                meters[i][j] = i == j ? 0 : router.meters(where.get(i), where.get(j));
            }
        }
    }

    // Claude's assistance: uses the observed load for the chosen day and hour
    public Plan plan(DayOfWeek day, int hourIndex, double target) {
        List<LotLoad> loads = new ArrayList<>();
        List<Integer> keep = new ArrayList<>();
        for (int i = 0; i < counted.size(); i++) {
            CountedLot c = counted.get(i);
            double share = occupancy.meanShare(c.id(), day, hourIndex);
            if (Double.isNaN(share)) continue;
            loads.add(new LotLoad(c.id(), names.get(i), c.inventory(), share * c.inventory()));
            keep.add(i);
        }
        double[][] m = new double[keep.size()][keep.size()];
        for (int a = 0; a < keep.size(); a++) {
            for (int b = 0; b < keep.size(); b++) m[a][b] = meters[keep.get(a)][keep.get(b)];
        }
        return new Plan(loads, OverflowRebalancer.solve(loads, m, target));
    }
}
