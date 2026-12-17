package edu.uark.hillpark.optimize;

import com.google.ortools.Loader;
import com.google.ortools.linearsolver.MPConstraint;
import com.google.ortools.linearsolver.MPObjective;
import com.google.ortools.linearsolver.MPSolver;
import com.google.ortools.linearsolver.MPVariable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Claude's assistance: moves overflow cars to nearby lots with room
public final class OverflowRebalancer {

    // Claude's assistance: solvers to try in order, in case one isn't available
    private static final String[] SOLVERS = {"SCIP", "CBC", "CP_SAT"};
    private static final double UNPLACED_PENALTY = 1_000_000;
    // Claude's assistance: flag for whether OR-Tools is loaded
    private static volatile boolean loaded;

    // Claude's assistance: record for one lot's load
    public record LotLoad(String id, String name, int spaces, double cars) {
        public double share() { return spaces == 0 ? 0 : cars / spaces; }
    }

    // Claude's assistance: record for one car move
    public record Move(LotLoad from, LotLoad to, int cars, double meters) { }

    // Claude's assistance: totals added up with streams
    public record Result(String status, String solver, Map<String, Integer> over, List<Move> moves,
                         Map<String, Integer> unplaced, double carMeters, long millis) {
        public int carsMoved() { return moves.stream().mapToInt(Move::cars).sum(); }

        public int carsUnplaced() { return unplaced.values().stream().mapToInt(Integer::intValue).sum(); }

        public int carsOver() { return over.values().stream().mapToInt(Integer::intValue).sum(); }

        public double averageMeters() { return carsMoved() == 0 ? 0 : carMeters / carsMoved(); }
    }

    private OverflowRebalancer() { }

    // CD06 / AS05; Claude's assistance: synchronized so it only loads once
    private static void load() {
        if (!loaded) {
            synchronized (OverflowRebalancer.class) {
                if (!loaded) {
                    Loader.loadNativeLibraries();
                    loaded = true;
                }
            }
        }
    }

    public static Result solve(List<LotLoad> lots, double[][] meters, double target) {
        // Claude's assistance: cars over target and room per lot
        Map<Integer, Integer> over = new LinkedHashMap<>(), room = new LinkedHashMap<>();
        for (int i = 0; i < lots.size(); i++) {
            LotLoad l = lots.get(i);
            double cap = target * l.spaces();
            if (l.cars() > cap + 1e-9) over.put(i, (int) Math.ceil(l.cars() - cap - 1e-9));
            else if (Math.floor(cap - l.cars()) >= 1) room.put(i, (int) Math.floor(cap - l.cars()));
        }
        Map<String, Integer> overById = new LinkedHashMap<>();
        over.forEach((i, n) -> overById.put(lots.get(i).id(), n));
        if (over.isEmpty()) return new Result("NO_OVERFLOW", "", overById, List.of(), Map.of(), 0, 0);

        load();
        MPSolver solver = null;
        String name = "";
        // CD06 / AS05; Claude's assistance: tries each solver until one works
        for (String s : SOLVERS) {
            solver = MPSolver.createSolver(s);
            if (solver != null) {
                name = s;
                break;
            }
        }
        if (solver == null) return new Result("NO_SOLVER", "", overById, List.of(), Map.of(), 0, 0);
        return solve(solver, name, lots, meters, over, room, overById);
    }

    private static Result solve(MPSolver solver, String name, List<LotLoad> lots, double[][] meters,
                                Map<Integer, Integer> over, Map<Integer, Integer> room, Map<String, Integer> overById) {
        try {
            double inf = Double.POSITIVE_INFINITY;
            // CD06 / AS05
            MPObjective objective = solver.objective();
            Map<Integer, MPConstraint> capacity = new LinkedHashMap<>();
            room.forEach((j, n) -> capacity.put(j, solver.makeConstraint(-inf, n, "room_" + lots.get(j).id())));

            Map<Integer, Map<Integer, MPVariable>> x = new LinkedHashMap<>();
            Map<Integer, MPVariable> u = new LinkedHashMap<>();
            for (var e : over.entrySet()) {
                int i = e.getKey();
                MPConstraint send = solver.makeConstraint(e.getValue(), e.getValue(), "send_" + lots.get(i).id());
                // CD06 / AS05
                MPVariable ui = solver.makeIntVar(0, e.getValue(), "unplaced_" + lots.get(i).id());
                send.setCoefficient(ui, 1);
                objective.setCoefficient(ui, UNPLACED_PENALTY);
                u.put(i, ui);
                Map<Integer, MPVariable> row = new LinkedHashMap<>();
                for (int j : room.keySet()) {
                    if (!Double.isFinite(meters[i][j])) continue;
                    MPVariable v = solver.makeIntVar(0, Math.min(e.getValue(), room.get(j)), "x_" + lots.get(i).id() + "_" + lots.get(j).id());
                    send.setCoefficient(v, 1);
                    capacity.get(j).setCoefficient(v, 1);
                    objective.setCoefficient(v, meters[i][j]);
                    row.put(j, v);
                }
                x.put(i, row);
            }
            // CD06 / AS05
            objective.setMinimization();

            // AS05
            MPSolver.ResultStatus status = solver.solve();
            boolean ok = status == MPSolver.ResultStatus.OPTIMAL || status == MPSolver.ResultStatus.FEASIBLE;
            List<Move> moves = new ArrayList<>();
            Map<String, Integer> unplaced = new LinkedHashMap<>();
            double total = 0;
            if (ok) {
                for (var ei : x.entrySet()) {
                    for (var ej : ei.getValue().entrySet()) {
                        int cars = (int) Math.round(ej.getValue().solutionValue());
                        if (cars > 0) {
                            double m = meters[ei.getKey()][ej.getKey()];
                            moves.add(new Move(lots.get(ei.getKey()), lots.get(ej.getKey()), cars, m));
                            total += cars * m;
                        }
                    }
                }
                u.forEach((i, v) -> {
                    int n = (int) Math.round(v.solutionValue());
                    if (n > 0) unplaced.put(lots.get(i).id(), n);
                });
            }
            // Claude's assistance: biggest moves first, then shortest walk
            moves.sort((a, b) -> b.cars() != a.cars() ? Integer.compare(b.cars(), a.cars()) : Double.compare(a.meters(), b.meters()));
            return new Result(status.name(), name, overById, moves, unplaced, total, solver.wallTime());
        } finally {
            // Claude's assistance: frees the solver's native memory
            solver.delete();
        }
    }
}
