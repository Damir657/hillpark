package edu.uark.hillpark.optimize;

import com.google.ortools.Loader;
import com.google.ortools.linearsolver.MPConstraint;
import com.google.ortools.linearsolver.MPObjective;
import com.google.ortools.linearsolver.MPSolver;
import com.google.ortools.linearsolver.MPVariable;

// Claude's assistance: picks at most K lots for the week
public final class LotCountOptimizer {

    // Claude's assistance: solver list and OR-Tools loaded flag
    private static final String[] SOLVERS = {"SCIP", "CBC", "CP_SAT"};
    private static volatile boolean loaded;

    // Claude's assistance: record for the chosen lots and status
    public record Result(int[] lotForDay, double objective, String solver, String status, long millis) {
        public boolean solved() {
            return "OPTIMAL".equals(status) || "FEASIBLE".equals(status);
        }
    }

    private LotCountOptimizer() { }

    // CD06 / AS05; Claude's assistance: synchronized so it only loads once
    private static void load() {
        if (!loaded) {
            synchronized (LotCountOptimizer.class) {
                if (!loaded) {
                    Loader.loadNativeLibraries();
                    loaded = true;
                }
            }
        }
    }

    public static Result solve(double[][] cost, int maxLots) {
        int days = cost.length;
        int lots = days == 0 ? 0 : cost[0].length;
        int[] none = new int[days];
        java.util.Arrays.fill(none, -1);
        if (days == 0 || lots == 0 || maxLots < 1) return new Result(none, 0, "", "NO_INPUT", 0);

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
        if (solver == null) return new Result(none, 0, "", "NO_SOLVER", 0);

        try {
            double inf = Double.POSITIVE_INFINITY;
            MPVariable[] y = new MPVariable[lots];
            // Claude's assistance: yes/no variable: is lot l used
            for (int l = 0; l < lots; l++) y[l] = solver.makeBoolVar("use_lot_" + l);
            MPVariable[][] x = new MPVariable[days][lots];
            // CD06 / AS05
            MPObjective objective = solver.objective();
            for (int d = 0; d < days; d++) {
                // CD06 / AS05; Claude's assistance: park in exactly one lot each day
                MPConstraint parkOnce = solver.makeConstraint(1, 1, "park_once_day_" + d);
                for (int l = 0; l < lots; l++) {
                    if (!Double.isFinite(cost[d][l])) continue;
                    x[d][l] = solver.makeBoolVar("park_d" + d + "_l" + l);
                    parkOnce.setCoefficient(x[d][l], 1);
                    // Claude's assistance: only park in a lot if it's picked
                    MPConstraint onlyPicked = solver.makeConstraint(-inf, 0, "picked_d" + d + "_l" + l);
                    onlyPicked.setCoefficient(x[d][l], 1);
                    onlyPicked.setCoefficient(y[l], -1);
                    objective.setCoefficient(x[d][l], cost[d][l]);
                }
            }
            // Claude's assistance: no more than maxLots lots picked for the week
            MPConstraint atMostK = solver.makeConstraint(0, maxLots, "at_most_k_lots");
            for (int l = 0; l < lots; l++) atMostK.setCoefficient(y[l], 1);
            // CD06 / AS05
            objective.setMinimization();

            // AS05
            MPSolver.ResultStatus status = solver.solve();
            int[] choice = none.clone();
            if (status == MPSolver.ResultStatus.OPTIMAL || status == MPSolver.ResultStatus.FEASIBLE) {
                for (int d = 0; d < days; d++) {
                    for (int l = 0; l < lots; l++) {
                        if (x[d][l] != null && x[d][l].solutionValue() > 0.5) choice[d] = l;
                    }
                }
            }
            double value = status == MPSolver.ResultStatus.OPTIMAL || status == MPSolver.ResultStatus.FEASIBLE ? objective.value() : 0;
            return new Result(choice, value, name, status.name(), solver.wallTime());
        } finally {
            // Claude's assistance: frees the solver's native memory
            solver.delete();
        }
    }
}
