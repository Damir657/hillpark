package edu.uark.hillpark.views;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import edu.uark.hillpark.occupancy.ParkingExcelReader;
import edu.uark.hillpark.optimize.OverflowPlanner;
import edu.uark.hillpark.optimize.OverflowRebalancer;
import edu.uark.hillpark.traffic.ModelCheck;
import edu.uark.hillpark.traffic.TrafficProfile;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

// CD07 / AS06 / AS07
@Route("transit-parking")
@PageTitle("HillPark · For Transit & Parking")
public class TransitParkingView extends VerticalLayout {

    private static final String AVERAGE_WEEKDAY = "Average weekday";

    // Claude's assistance: staff page with the overflow and traffic models
    public TransitParkingView(OverflowPlanner planner, TrafficProfile traffic) {
        addClassName("hp-page");
        setWidthFull();
        setMaxWidth("1100px");
        getStyle().set("margin", "0 auto");

        H1 title = new H1("For Transit & Parking");
        title.addClassName("hp-title");
        // Claude's assistance: RouterLink = a link to another page in the app
        add(new RouterLink("← Back to HillPark", ScheduleView.class), title, overflowSection(planner), modelSection(traffic));
    }

    // Claude's assistance: overflow model section
    private VerticalLayout overflowSection(OverflowPlanner planner) {
        Select<String> day = new Select<>();
        day.setLabel("Day");
        List<String> days = new ArrayList<>(List.of(AVERAGE_WEEKDAY));
        for (int d = 1; d <= 5; d++) days.add(DayOfWeek.of(d).getDisplayName(TextStyle.FULL, Locale.US));
        day.setItems(days);
        day.setValue(AVERAGE_WEEKDAY);

        Select<String> hour = new Select<>();
        hour.setLabel("Hour");
        hour.setItems(ParkingExcelReader.HOURS);
        hour.setValue("11AM-12PM");

        NumberField target = new NumberField("Target fullness (%)");
        target.setValue(85.0);
        target.setMin(50);
        target.setMax(100);
        target.setStep(1);

        // CD07 / CD08 / AS06
        Grid<OverflowRebalancer.Move> moves = new Grid<>();
        moves.addColumn(m -> m.from().name()).setHeader("From");
        moves.addColumn(m -> m.to().name()).setHeader("To");
        moves.addColumn(OverflowRebalancer.Move::cars).setHeader("Cars");
        moves.addColumn(m -> String.format(Locale.US, "%.0f m", m.meters())).setHeader("Extra walk");
        moves.setAllRowsVisible(true);

        Paragraph summary = new Paragraph("Pick a day, an hour and a target, then run the model.");

        // Claude's assistance: runs the model and shows the results
        Button run = new Button("Run model", e -> {
            Double t = target.getValue();
            if (t == null || t < 50 || t > 100) {
                moves.setItems(List.of());
                summary.setText("Enter a target between 50% and 100%.");
                return;
            }
            DayOfWeek d = day.getValue().equals(AVERAGE_WEEKDAY) ? null : DayOfWeek.of(days.indexOf(day.getValue()));
            OverflowPlanner.Plan plan = planner.plan(d, ParkingExcelReader.HOURS.indexOf(hour.getValue()), t / 100.0);
            OverflowRebalancer.Result r = plan.result();
            moves.setItems(r.moves());
            String over = plan.lots().stream().filter(l -> r.over().containsKey(l.id()))
                    .map(l -> String.format(Locale.US, "%s (%.1f%% full, %d over)", l.name(), 100 * l.share(), r.over().get(l.id())))
                    .collect(Collectors.joining(", "));  // CD08
            summary.setText(r.carsOver() == 0
                    ? "No counted lot is above the target at this hour."
                    : String.format(Locale.US, "Over the target: %s. %s, %.0f m of extra walking per moved car on average. Solver: %s, %s.",
                        over, r.carsUnplaced() > 0
                                ? String.format(Locale.US, "Moving %d cars helps, but %d cars have nowhere to go under the target", r.carsMoved(), r.carsUnplaced())
                                : String.format(Locale.US, "Moving %d cars fixes it", r.carsMoved()),
                        r.averageMeters(), r.solver(), r.status()));
        });
        run.addThemeVariants(ButtonVariant.LUMO_PRIMARY);  // CD08

        // CD08 / AS07
        HorizontalLayout controls = new HorizontalLayout(day, hour, target, run);
        controls.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.END);
        controls.getStyle().set("flex-wrap", "wrap");

        Paragraph about = new Paragraph("Uses Transit & Parking's hourly counts for the lots and garages they count, and walking "
                + "distances between those lots along the campus paths. Planned with Google OR-Tools.");
        VerticalLayout section = new VerticalLayout(new H2("Where should overflow cars go?"), about, controls, summary, moves);
        section.setPadding(false);
        section.addClassName("hp-box");
        return section;
    }

    // CD07 / CD08 / AS06; Claude's assistance: table of each traffic model's R², MSE and top inputs
    private VerticalLayout modelSection(TrafficProfile traffic) {
        Grid<ModelCheck> checks = new Grid<>();
        checks.addColumn(c -> c.model().toString()).setHeader("Model");
        checks.addColumn(c -> String.format(Locale.US, "%.2f", c.r2())).setHeader("R² (higher is better)");
        checks.addColumn(c -> String.format(Locale.US, "%.4f", c.mse())).setHeader("MSE (lower is better)");
        checks.addColumn(c -> c.importance().stream().limit(3)
                .map(f -> String.format(Locale.US, "%s %.0f%%", f.name(), 100 * f.share()))
                .collect(Collectors.joining(", "))).setHeader("Top inputs");
        checks.setItems(traffic.checks());
        checks.setAllRowsVisible(true);

        Paragraph about = new Paragraph(String.format(Locale.US,
                "The traffic forecast predicts each road's speed compared with free flow, from TomTom readings logged %s. "
                        + "Each model trained on the oldest %,d readings and was tested on the newest %,d (from %s on), which it never saw. "
                        + "\"Best tested\" in the app uses: %s.",
                traffic.coverage(), traffic.trainRows(), traffic.testRows(), traffic.testFrom(), traffic.best()));
        VerticalLayout section = new VerticalLayout(new H2("How the traffic models did"), about, checks);
        section.setPadding(false);
        section.addClassName("hp-box");
        return section;
    }
}
