package edu.uark.hillpark.views;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.component.details.Details;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.ListItem;
import com.vaadin.flow.component.html.OrderedList;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.html.UnorderedList;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.component.timepicker.TimePicker;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.theme.lumo.Lumo;
import edu.uark.hillpark.data.CampusBuilding;
import edu.uark.hillpark.data.CampusData;
import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.data.ParkingLot;
import edu.uark.hillpark.drive.Origin;
import edu.uark.hillpark.map.BaseMapSvg;
import edu.uark.hillpark.map.OverlaySvg;
import edu.uark.hillpark.permit.PermitChoice;
import edu.uark.hillpark.permit.PermitRules;
import edu.uark.hillpark.permit.PermitType;
import edu.uark.hillpark.plan.ClassMeeting;
import edu.uark.hillpark.plan.DayPlan;
import edu.uark.hillpark.plan.Preferences;
import edu.uark.hillpark.plan.Recommender;
import edu.uark.hillpark.plan.ScheduleReader;
import edu.uark.hillpark.plan.Suggestion;
import edu.uark.hillpark.plan.WeekOption;
import edu.uark.hillpark.plan.WeekPlan;
import edu.uark.hillpark.space.FillRisk;
import edu.uark.hillpark.traffic.TrafficModelChoice;
import edu.uark.hillpark.map.MapProjection;
import edu.uark.hillpark.transit.AddressLookup;
import edu.uark.hillpark.transit.HomeBus;
import edu.uark.hillpark.transit.HomeBusPlanner;
import edu.uark.hillpark.transit.ParkAndRide;
import edu.uark.hillpark.walk.WalkRouter;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

// CD07 / AS06 / AS07; Claude's assistance: @CssImport loads the app's own stylesheets
@Route("")
@PageTitle("HillPark · UARK parking for your class schedule")
@CssImport("./styles/map.css")
@CssImport("./styles/hillpark.css")
public class ScheduleView extends VerticalLayout {

    // AS06 / AS07
    private static final int SHOW_PER_DAY = 5;
    // Claude's assistance: browser storage keys and the campus time zone
    private static final String SAVE_KEY = "hillpark.schedule";
    private static final String MODE_KEY = "hillpark.mode";
    private static final ZoneId CAMPUS_TIME = ZoneId.of("America/Chicago");
    // Claude's assistance: Tesseract.js link for reading screenshots
    private static final String OCR_SCRIPT = "https://cdn.jsdelivr.net/npm/tesseract.js@5.1.1/dist/tesseract.min.js";

    private static final List<DayOfWeek> WEEKDAYS = List.of(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);

    // Claude's assistance: the services Spring passes into this page
    private final CampusData data;
    private final Recommender recommender;
    private final WalkRouter router;
    private final OverlaySvg overlay;
    private final MapProjection projection;
    private final HomeBusPlanner homeBus;
    private final AddressLookup addresses;

    // ---- the schedule form
    // CD07 / AS06 / AS07; Claude's assistance: Details = a section that folds open and shut
    private final Select<PermitType> permitType = new Select<>();
    private final ComboBox<String> permitDetail = new ComboBox<>();
    private final Checkbox includePay = new Checkbox("Also show pay-by-the-hour lots and garages");
    private final TextField homeAddress = new TextField("Home address");
    private final Span ocrStatus = new Span();
    private final Button ocrPick = new Button("Fill in from a screenshot", VaadinIcon.CAMERA.create());
    private final VerticalLayout classList = new VerticalLayout();
    private final List<ClassRow> rows = new ArrayList<>();
    private final Details setup = new Details();
    private final Button findButton = new Button("Show my parking", VaadinIcon.MAP_MARKER.create());

    // ---- "More options" (the search's preferences)
    // CD07
    private final Select<Preferences.Pace> pace = new Select<>();
    private final Select<Integer> early = new Select<>();
    private final Select<Preferences.Priority> priority = new Select<>();
    private final Select<Origin> origin = new Select<>();
    private final Select<TrafficModelChoice> trafficModel = new Select<>();
    private final Checkbox avoidFull = new Checkbox("Steer me away from lots that are likely full", true);
    private final Checkbox adaOnly = new Checkbox("ADA spaces only");

    // ---- the "today" card
    // Claude's assistance: parts of the results card
    private final Button driveButton = new Button("Drive", VaadinIcon.CAR.create());
    private final Button busButton = new Button("Bus", VaadinIcon.BUS.create());
    private final OrderedList steps = new OrderedList();
    private final Span switchLabel = new Span("Top lots");
    private final VerticalLayout results = new VerticalLayout();
    private final Tabs dayTabs = new Tabs();
    private final Span dayLabel = new Span();
    private final H2 headline = new H2();
    private final Span sub = new Span();
    private final Div chips = new Div();
    private final Div classLine = new Div();
    private final Div lotPills = new Div();
    private final CampusMap map;
    private final UnorderedList why = new UnorderedList();
    private final Details whyBox = new Details("Why this lot?", why);
    private final Paragraph bus = new Paragraph();
    private final Details weekBox = new Details();

    // Claude's assistance: the light/dark mode button
    private final Button themeButton = new Button();
    private boolean dark;

    // ---- what's showing
    // Claude's assistance: the plan currently on screen
    private WeekPlan plan;
    private List<DayPlan> classDays = List.of();
    private DayPlan day;
    private int pick;
    private Set<String> allowedIds = Set.of();
    private GeoPoint home;
    private boolean busMode;

    // Claude's assistance: builds the main page
    public ScheduleView(CampusData data, Recommender recommender, WalkRouter router, BaseMapSvg baseMap,
                        HomeBusPlanner homeBus, AddressLookup addresses) {
        this.data = data;
        this.recommender = recommender;
        this.router = router;
        this.homeBus = homeBus;
        this.addresses = addresses;
        this.projection = baseMap.projection();
        this.map = new CampusMap(baseMap.projection());
        this.overlay = new OverlaySvg(baseMap.projection());
        map.onLotClick(this::onMapLotClicked);
        addClassName("hp-page");  // CD07 / AS06 / AS07
        setWidthFull();
        setMaxWidth("1100px");
        getStyle().set("margin", "0 auto");

        results.setPadding(false);
        results.setSpacing(false);
        results.addClassName("hp-results");
        results.getElement().setAttribute("role", "region");
        results.getElement().setAttribute("aria-label", "Your parking plan");
        results.setVisible(false);
        buildTodayCard();

        setup.setSummaryText("Your schedule");
        setup.addClassNames("hp-box", "hp-setup");
        Paragraph intro = new Paragraph("Tell HillPark your permit and your classes. It picks the best lot for each class day, "
                + "shows the walk on the map, and remembers your schedule on this device.");
        intro.addClassName("hp-intro");
        setup.add(intro, permitSection(), classSection(), addressSection(), optionsSection(), findButtons());
        setup.setOpened(true);
        setup.setWidthFull();

        add(header(), results, setup);
        addRow();

        // light by default, dark if the computer is set to dark; then reload the saved schedule, if any
        setDark(false);
        // Claude's assistance: on open: dark mode and saved schedule
        addAttachListener(e -> {
            e.getUI().getPage().executeJs("return window.matchMedia('(prefers-color-scheme: dark)').matches")
                    .then(Boolean.class, this::setDark);
            e.getUI().getPage().executeJs("try { return (localStorage.getItem($1) || '') + '\\u0001' + (localStorage.getItem($0) || ''); }"
                    + " catch (e) { return ''; }", SAVE_KEY, MODE_KEY).then(String.class, saved -> {
                int cut = saved.indexOf('\u0001');
                if (cut < 0) return;
                busMode = saved.substring(0, cut).equals("bus");
                restore(saved.substring(cut + 1));
            });
        });
    }

    // ================================================================ header and theme

    // CD07; Claude's assistance: page header
    private Component header() {
        Image logo = new Image("images/hillpark-logo.png", "");
        logo.addClassName("hp-logo");
        H1 title = new H1("HillPark");
        title.addClassName("hp-title");
        Span tagline = new Span("The best UARK lot for each day of your class schedule");
        tagline.addClassName("hp-tagline");
        Div name = new Div(title, tagline);
        themeButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ICON);
        themeButton.addClickListener(e -> setDark(!dark));
        HorizontalLayout header = new HorizontalLayout(logo, name, new RouterLink("For Transit & Parking", TransitParkingView.class), themeButton);
        header.addClassName("hp-header");
        header.getElement().setAttribute("role", "banner");
        header.setPadding(false);
        header.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        header.setWidthFull();
        header.setFlexGrow(1, name);   // pushes the toggle to the right edge
        return header;
    }

    // Claude's assistance: turns dark mode on or off
    private void setDark(boolean on) {
        dark = on;
        // set it on <html>, not <body>, so the whole page turns dark, including below the first screen
        UI.getCurrent().getPage().executeJs("document.documentElement.setAttribute('theme', $0)", on ? Lumo.DARK : "");
        themeButton.setIcon(on ? VaadinIcon.SUN_O.create() : VaadinIcon.MOON_O.create());
        themeButton.setTooltipText(on ? "Switch to light mode" : "Switch to dark mode");
        themeButton.setAriaLabel(on ? "Switch to light mode" : "Switch to dark mode");
    }

    // ================================================================ the "today" card

    // Claude's assistance: lays out the results card
    private void buildTodayCard() {
        dayTabs.addSelectedChangeListener(e -> {
            int i = dayTabs.getSelectedIndex();
            if (i >= 0 && i < classDays.size() && classDays.get(i) != day) showDay(classDays.get(i));
        });

        dayTabs.getElement().setAttribute("aria-label", "Class days");
        dayLabel.addClassName("hp-label");
        headline.addClassName("hp-headline");
        sub.addClassName("hp-sub");
        chips.addClassName("hp-chips");
        classLine.addClassName("hp-classes");
        lotPills.addClassName("hp-lots");
        lotPills.getElement().setAttribute("role", "group");
        lotPills.getElement().setAttribute("aria-label", "Top lots");
        switchLabel.addClassName("hp-label");
        steps.addClassName("hp-steps");
        bus.addClassName("hp-callout");
        whyBox.addClassName("hp-minor");

        // Drive / Bus: two halves of one switch at the top of the card, with the day beside it
        driveButton.addClickListener(e -> setMode(false));
        busButton.addClickListener(e -> setMode(true));
        Div modes = new Div(driveButton, busButton);
        modes.addClassName("hp-modes");
        modes.getElement().setAttribute("role", "group");
        modes.getElement().setAttribute("aria-label", "How you get to campus");
        Div top = new Div(modes, dayLabel);
        top.addClassName("hp-card-top");

        // the answer first (lot, time to be parked, the facts), then the map with the classes as its caption
        Span credit = new Span("Map data © OpenStreetMap contributors (ODbL). Address search by Nominatim. Screenshot reading by Tesseract.js.");
        credit.getStyle().set("font-size", "var(--lumo-font-size-xs)").set("color", "var(--lumo-secondary-text-color)");
        VerticalLayout card = new VerticalLayout(top, headline, sub, chips, map, classLine, credit, switchLabel, lotPills, steps, bus, whyBox);
        card.addClassName("hp-today");
        card.setSpacing(false);
        card.setWidthFull();

        weekBox.addClassNames("hp-box", "hp-minor");
        weekBox.setWidthFull();
        results.add(dayTabs, card, weekBox);
    }

    // Claude's assistance: shows one day and labels it Today / Tomorrow
    private void showDay(DayPlan d) {
        day = d;
        dayTabs.setSelectedIndex(classDays.indexOf(d));
        showClasses(d);
        bus.setText(d.bus().map(b -> busLine(b.trip())).orElse(""));
        bus.setVisible(d.bus().isPresent());

        int offset = daysFromToday(d.day());
        String name = d.day().getDisplayName(TextStyle.FULL, Locale.US);
        dayLabel.setText(offset == 0 ? "Today · " + name : offset == 1 ? "Tomorrow · " + name : name);
        render();
    }

    // AS07 / CD09; Claude's assistance: day's classes listed under the map
    private void showClasses(DayPlan d) {
        classLine.removeAll();
        Map<String, Integer> numbers = new LinkedHashMap<>();
        for (ClassMeeting m : d.meetings()) numbers.putIfAbsent(m.building().name(), numbers.size() + 1);
        for (ClassMeeting m : d.meetings()) {
            Span num = new Span(String.valueOf(numbers.get(m.building().name())));
            num.addClassName("hp-num");
            Span time = new Span(Recommender.clock(m.start()));
            time.addClassName("hp-time");
            Span one = new Span(num, time, new Span(Recommender.shortName(m.building())));
            one.addClassName("hp-class-stop");
            classLine.add(one);
        }
    }

    // Claude's assistance: switches Drive/Bus and saves the choice in the browser
    private void setMode(boolean bus) {
        busMode = bus;
        UI.getCurrent().getPage().executeJs("try { localStorage.setItem($0, $1); } catch (e) {}", MODE_KEY, bus ? "bus" : "drive");
        if (day != null) render();
    }

    // Claude's assistance: shows or hides parts of the card for drive or bus mode
    private void render() {
        driveButton.setThemeName(busMode ? "tertiary" : "primary");
        busButton.setThemeName(busMode ? "primary" : "tertiary");
        driveButton.getElement().setAttribute("aria-pressed", String.valueOf(!busMode));
        busButton.getElement().setAttribute("aria-pressed", String.valueOf(busMode));
        map.setBusMode(busMode);
        switchLabel.setVisible(!busMode);
        lotPills.setVisible(!busMode);
        whyBox.setVisible(!busMode);
        steps.setVisible(busMode);
        if (busMode) {
            showBus();
        } else {
            bus.setVisible(day.bus().isPresent());   // the park & ride line the bus view hid comes back
            selectLot(0);
        }
    }

    // Claude's assistance: shows the selected lot
    private void selectLot(int i) {
        pick = i;
        Suggestion s = day.suggestions().get(i);
        setHeadline("Park at ", s.lot().name());

        // the one time to act on gets its own line; the other facts become chips under it
        sub.removeAll();
        sub.add(new Span("Be parked by "), when(Recommender.clock(s.parkAt())));
        chips.removeAll();
        chips.add(chip(Recommender.minutes(s.walkMinutes()), " walking, there and back", false));
        Optional<String> open = openSpots(s);
        if (open.isPresent()) {
            String o = open.get();
            boolean full = o.endsWith("(likely full)");
            chips.add(chip(o.substring(0, o.indexOf(" spots")), " spots open when you get there" + (full ? ", likely full" : ""), full));
        } else {
            s.fill().ifPresent(f -> chips.add(chip(null, fullness(f), false)));
        }
        if (s.trafficMinutes() >= 0.5) {
            chips.add(chip(String.format(Locale.US, "+%.0f min", s.trafficMinutes()), " traffic", false));
        }

        lotPills.removeAll();
        List<Suggestion> top = top(day);
        for (int k = 0; k < top.size(); k++) {
            Suggestion o = top.get(k);
            int index = k;
            String spots = openSpots(o).map(x -> " · " + x.substring(0, x.indexOf(" of ")) + " open").orElse("");
            Button b = new Button((k + 1) + ". " + o.lot().name() + " · " + Recommender.minutes(o.walkMinutes()) + spots,
                    e -> selectLot(index));
            if (k == i) b.addThemeVariants(ButtonVariant.LUMO_PRIMARY);  // CD08
            b.getElement().setAttribute("aria-pressed", String.valueOf(k == i));
            lotPills.add(b);
        }

        why.removeAll();
        s.reasons().forEach(r -> why.add(new ListItem(r)));

        List<ParkingLot> picks = top.stream().map(Suggestion::lot).toList();
        List<GeoPoint> walkTo = router.route(s.lot(), day.first().building());
        List<GeoPoint> walkBack = day.last().building().equals(day.first().building())
                ? null : router.route(s.lot(), day.last().building());
        OverlaySvg.View view = overlay.day(data.lots(), allowedIds, day.meetings(), picks, i, walkTo, walkBack);
        map.show(view);   // glides the map to frame the new route
        map.describe("Campus map: the walk from " + s.lot().name() + " to " + Recommender.shortName(day.first().building())
                + ". Use the Top lots buttons below the map to switch lots.");
    }

    // CD07 / AS06 / AS07; Claude's assistance: handles a lot clicked on the map
    private void onMapLotClicked(String lotId) {
        if (day != null && !busMode) {
            List<Suggestion> top = top(day);
            for (int k = 0; k < top.size(); k++) {
                if (top.get(k).lot().id().equals(lotId)) {
                    if (k != pick) selectLot(k);
                    return;
                }
            }
        }
        data.lot(lotId).ifPresent(l -> Notification.show(l.name()
                        + (allowedIds.contains(lotId) ? ": your permit works here, but it's a longer walk" : ": not for your permit"),
                3000, Notification.Position.BOTTOM_START));
    }

    // Claude's assistance: shows the bus plan
    private void showBus() {
        double pace = prefs().pace().metersPerMinute();
        Optional<HomeBus> plan = home == null ? Optional.empty()
                : homeBus.plan(home, day.day(), day.first(), day.last(), prefs());
        steps.removeAll();
        sub.removeAll();
        chips.removeAll();
        if (plan.isEmpty()) {
            headline.setText(home == null ? "Add your home address" : "No direct bus from home");
            sub.setText(home == null
                    ? "Type it under Your schedule to see which bus to take and where to get on."
                    : "No Razorback Transit stop within about a 15-minute walk of your address has a single ride that gets you to class on time.");
            if (home == null) {
                Button add = new Button("Add my address", VaadinIcon.HOME.create(), e -> {
                    setup.setOpened(true);
                    homeAddress.focus();
                });
                add.addThemeVariants(ButtonVariant.LUMO_SMALL);
                chips.add(add);
            }
            bus.setVisible(day.bus().isPresent());   // park & ride is still an option
            map.show(overlay.day(data.lots(), allowedIds, day.meetings(), List.of(), -1, null, null));
            map.describe("Campus map of your classes for the day.");
            return;
        }
        HomeBus b = plan.get();
        ParkAndRide.Ride in = b.in();
        bus.setVisible(false);
        setHeadline("Take ", in.route() + " at " + Recommender.clock(in.departs()));
        sub.add(new Span("Leave home by "), when(Recommender.clock(b.leaveHome())));
        chips.add(chip(Recommender.clock(b.atClass()), " at class", false));

        steps.add(new ListItem(String.format(Locale.US, "Leave home by %s and walk %s to the %s stop.",
                Recommender.clock(b.leaveHome()), Recommender.minutes(in.walkBeforeM() / pace), in.board().name())));
        steps.add(new ListItem(String.format(Locale.US, "Take %s at %s.", in.route(), Recommender.clock(in.departs()))));
        steps.add(new ListItem(String.format(Locale.US, "Get off at %s at %s.", in.alight().name(), Recommender.clock(in.arrives()))));
        steps.add(new ListItem(String.format(Locale.US, "Walk %s to %s. You're there by %s.", Recommender.minutes(in.walkAfterM() / pace),
                Recommender.shortName(day.first().building()), Recommender.clock(b.atClass()))));
        steps.add(new ListItem(b.back().map(r -> String.format(Locale.US, "Going home: %s from %s at %s, home by %s.", r.route(),
                        r.board().name(), Recommender.clock(r.departs()), b.home().map(Recommender::clock).orElse("?")))
                .orElse("No bus runs home after your last class ends. Plan another way back.")));

        // on the map: the ride in the route's own color, the stops, and the walk from the stop to class
        List<OverlaySvg.Line> lines = new ArrayList<>();
        lines.add(new OverlaySvg.Line(in.path(), "hp-bus", in.color()));
        map.setBusColor(in.color());
        lines.add(new OverlaySvg.Line(router.route(in.alight().location(), day.first().building().location()), "hp-route", null));
        List<OverlaySvg.Marker> markers = new ArrayList<>();
        markers.add(new OverlaySvg.Marker(in.alight().location(), "Get off: " + in.alight().name(), "hp-stop", false));
        if (projection.contains(in.board().location())) {
            markers.add(new OverlaySvg.Marker(in.board().location(), "Get on: " + in.board().name(), "hp-stop hp-stop-back", true));
        }
        map.show(overlay.dayWith(data.lots(), allowedIds, day.meetings(), List.of(), -1, lines, markers));
        map.describe("Campus map: the " + in.route() + " ride to " + in.alight().name() + " and the walk to "
                + Recommender.shortName(day.first().building()) + ".");
    }

    // Claude's assistance: estimated open spaces when you arrive, rounded to 5
    private static Optional<String> openSpots(Suggestion s) {
        int stalls = s.lot().stalls();
        if (stalls <= 0) return Optional.empty();
        return s.fill().map(f -> {
            int open = Math.min(stalls, (int) Math.round(stalls * (1 - f.share()) / 5.0) * 5);
            String of = (s.lot().stallsOfficial() ? " of " : " of ~") + stalls;
            return open <= 0 ? "0" + of + " spots open (likely full)" : "~" + open + of + " spots open";
        });
    }

    // Claude's assistance: the day's top few lots
    private static List<Suggestion> top(DayPlan d) {
        return d.suggestions().stream().limit(SHOW_PER_DAY).toList();
    }

    // Claude's assistance: small text helpers
    private static Span bold(String text) {
        Span s = new Span(text);
        s.getStyle().set("font-weight", "700").set("color", "var(--lumo-body-text-color)");
        return s;
    }

    private static Span when(String time) {
        Span s = new Span(time);
        s.addClassName("hp-when");
        return s;
    }

    private void setHeadline(String verb, String answer) {
        headline.removeAll();
        Span v = new Span(verb);
        v.addClassName("hp-verb");
        headline.add(v, new Span(answer));
    }

    private static Span chip(String strong, String rest, boolean warn) {
        Span c = new Span();
        c.addClassName("hp-chip");
        if (warn) c.addClassName("is-warn");
        if (strong != null) c.add(bold(strong));
        c.add(new Span(rest));
        return c;
    }

    // CD07 / AS06 / AS07; Claude's assistance: red error style at the top of the screen
    private static void warn(String message) {
        Notification n = Notification.show(message, 5000, Notification.Position.TOP_CENTER);
        n.addThemeVariants(NotificationVariant.LUMO_ERROR);
    }

    // Claude's assistance: days from today to that weekday (0 = today)
    private static int daysFromToday(DayOfWeek d) {
        int today = LocalDate.now(CAMPUS_TIME).getDayOfWeek().getValue();
        return Math.floorMod(d.getValue() - today, 7);
    }

    // ================================================================ the schedule form

    // Claude's assistance: screenshot upload and text reading
    private Component screenshotImport() {
        Div box = new Div();
        Element input = new Element("input");
        input.setAttribute("type", "file");
        input.setAttribute("accept", "image/*");
        input.getStyle().set("display", "none");
        input.addEventListener("hp-ocr-start", e -> {
            ocrStatus.setText("Reading your schedule… the first time takes about 10 seconds.");
            ocrStatus.removeClassNames("is-ok", "is-error");
            ocrPick.setEnabled(false);
            // a picture pasted or dropped while the form is folded away: open it so the progress shows
            setup.setOpened(true);
            box.getElement().executeJs("this.scrollIntoView({ block: 'nearest' })");
        });
        input.addEventListener("hp-ocr", e -> onScheduleText(e.getEventData().getString("event.detail")))
                .addEventData("event.detail");
        input.addEventListener("hp-ocr-bad", e -> {
            ocrStatus.setText("That file isn't a picture. Drop a screenshot (PNG or JPG) of your schedule.");
            ocrStatus.removeClassName("is-ok");
            ocrStatus.addClassName("is-error");
            setup.setOpened(true);
        });

        Button pick = ocrPick;
        // open the file picker in the browser itself; a round trip to the server first would make the browser block it
        pick.getElement().executeJs("this.addEventListener('click', () => $0.click())", input);
        // This part has to be JavaScript because Tesseract.js only runs in the browser. It reads the picture on
        // the user's device and hands the text back to Java through the hp-ocr events we listen for above.
        // The __hp flag keeps it from hooking up the listeners twice if the page gets reattached.
        input.addAttachListener(e -> input.executeJs("""
                const input = this;
                if (input.__hp) return;
                input.__hp = true;
                const read = async (file) => {
                  input.dispatchEvent(new CustomEvent('hp-ocr-start'));
                  try {
                    if (!window.Tesseract) await new Promise((ok, bad) => {
                      const s = document.createElement('script'); s.src = $0; s.onload = ok; s.onerror = bad; document.head.appendChild(s);
                    });
                    const r = await Tesseract.recognize(file, 'eng');
                    input.dispatchEvent(new CustomEvent('hp-ocr', { detail: r.data.text }));
                  } catch (err) {
                    input.dispatchEvent(new CustomEvent('hp-ocr', { detail: '' }));
                  }
                  input.value = '';
                };
                input.addEventListener('change', () => input.files[0] && read(input.files[0]));
                document.addEventListener('paste', (ev) => {
                  const item = [...(ev.clipboardData?.items || [])].find(i => i.type.startsWith('image/'));
                  if (item) { ev.preventDefault(); read(item.getAsFile()); }
                });
                // drag and drop: a picture dropped anywhere on the page is read like an upload (and never opens in
                // the tab in place of the app); the panel lights up while a file is dragged over the page
                const box = input.parentElement;
                const isFile = (ev) => [...(ev.dataTransfer?.types || [])].includes('Files');
                let drags = 0;
                document.addEventListener('dragenter', (ev) => {
                  if (isFile(ev) && ++drags === 1) box.classList.add('is-drag');
                });
                document.addEventListener('dragleave', (ev) => {
                  if (isFile(ev) && --drags <= 0) { drags = 0; box.classList.remove('is-drag'); }
                });
                document.addEventListener('dragover', (ev) => {
                  if (!isFile(ev)) return;
                  ev.preventDefault();
                  ev.dataTransfer.dropEffect = 'copy';
                });
                document.addEventListener('drop', (ev) => {
                  if (!isFile(ev)) return;
                  ev.preventDefault();
                  drags = 0;
                  box.classList.remove('is-drag');
                  const file = [...ev.dataTransfer.files].find(f => f.type.startsWith('image/'));
                  if (file) read(file);
                  else input.dispatchEvent(new CustomEvent('hp-ocr-bad'));
                });
                """, OCR_SCRIPT));

        // Claude's assistance: hint and status text
        Span hint = new Span("Drag it here or paste it with Cmd+V / Ctrl+V. The list view of your UAConnect schedule works best. "
                + "The picture is read on your device and never uploaded.");
        hint.addClassName("hp-hint");
        ocrStatus.addClassName("hp-ocr-status");
        ocrStatus.getElement().setAttribute("role", "status");   // screen readers announce "Found 4 classes"
        box.add(pick, hint, ocrStatus);
        box.addClassName("hp-import");
        box.getElement().appendChild(input);
        return box;
    }

    // Claude's assistance: fills class rows from screenshot text
    private void onScheduleText(String text) {
        ocrPick.setEnabled(true);
        List<ScheduleReader.Found> found = text == null ? List.of() : ScheduleReader.read(text, data.destinations());
        if (found.isEmpty()) {
            ocrStatus.setText("Couldn't find any class times in that picture. Try a closer crop of the list view, or type them in.");
            ocrStatus.addClassName("is-error");
            return;
        }
        clearRows();
        for (ScheduleReader.Found f : found) {
            addRow().fill(f.building().orElse(null), f.days().isEmpty() ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(f.days()),
                    f.start(), f.end());
        }
        long missing = found.stream().filter(f -> f.building().isEmpty() || f.days().isEmpty()).count();
        ocrStatus.setText(String.format(Locale.US, "Found %d class%s.%s Check them, then tap Show my parking.", found.size(),
                found.size() == 1 ? "" : "es", missing == 0 ? "" : " " + missing + " still need a building or days."));
        ocrStatus.addClassName(missing == 0 ? "is-ok" : "is-error");
        setup.setOpened(true);
    }

    // Claude's assistance: small heading for one part of the form
    private static Span sectionLabel(String text) {
        Span s = new Span(text);
        s.addClassNames("hp-label", "hp-section");
        return s;
    }

    // AS06 / AS07; Claude's assistance: permit section of the form
    private Component permitSection() {
        permitType.setLabel("Permit");
        permitType.setItems(PermitType.values());
        permitType.setItemLabelGenerator(PermitType::label);
        permitType.setValue(PermitType.COMMUTER);
        permitType.setHelperText(PermitType.COMMUTER.covers());
        permitType.addValueChangeListener(e -> onPermitTypeChanged());
        permitType.setWidth("20em");
        permitType.setMaxWidth("100%");
        permitDetail.setVisible(false);
        permitDetail.setPlaceholder("Choose one");
        permitDetail.addValueChangeListener(e -> permitDetail.setInvalid(false));

        HorizontalLayout row = new HorizontalLayout(permitType, permitDetail);
        row.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.BASELINE);
        row.setWrap(true);
        VerticalLayout section = new VerticalLayout(sectionLabel("Your permit"), row, includePay);
        section.setPadding(false);
        section.setSpacing(false);
        section.addClassName("hp-form-section");
        return section;
    }

    // CD07 / AS07; Claude's assistance: optional home address for the bus
    private Component addressSection() {
        homeAddress.setPlaceholder("e.g. 1 E Center St, Fayetteville");
        homeAddress.setWidth("24em");
        homeAddress.setMaxWidth("100%");
        homeAddress.setClearButtonVisible(true);
        homeAddress.setHelperText("Used only to find the bus stop near you. Saved on this device.");
        homeAddress.addValueChangeListener(e -> homeAddress.setInvalid(false));
        VerticalLayout section = new VerticalLayout(sectionLabel("Taking the bus? (optional)"), homeAddress);
        section.setPadding(false);
        section.setSpacing(false);
        section.addClassName("hp-form-section");
        return section;
    }

    // Claude's assistance: the "More options" settings, folded into a Details box
    private Component optionsSection() {
        pace.setLabel("Walking pace");
        pace.setItems(Preferences.Pace.values());
        pace.setValue(Preferences.Pace.AVERAGE);
        early.setLabel("Get to class early by");
        early.setItems(0, 5, 10, 15, 20);
        early.setItemLabelGenerator(m -> m + " min");
        early.setValue(10);
        priority.setLabel("Traffic or walking?");
        priority.setItems(Preferences.Priority.values());
        priority.setValue(Preferences.Priority.BALANCED);
        origin.setLabel("Coming from");
        origin.setItems(Origin.values());
        origin.setValue(Origin.NOT_SURE);
        trafficModel.setLabel("Traffic forecast");
        trafficModel.setItems(TrafficModelChoice.values());
        trafficModel.setValue(TrafficModelChoice.BEST);
        Div fields = new Div(pace, early, priority, origin, trafficModel);
        fields.getStyle().set("display", "flex").set("flex-wrap", "wrap").set("gap", "0 var(--lumo-space-m)");
        VerticalLayout body = new VerticalLayout(fields, avoidFull, adaOnly);
        body.setPadding(false);
        body.setSpacing(false);
        Details more = new Details("More options (optional)", body);
        more.addClassName("hp-form-section");
        return more;
    }

    // Claude's assistance: reads the options into a Preferences record
    private Preferences prefs() {
        return new Preferences(priority.getValue(), early.getValue(), pace.getValue(), origin.getValue(),
                avoidFull.getValue(), trafficModel.getValue());
    }

    // Claude's assistance: shows the permit detail box when needed
    private void onPermitTypeChanged() {
        PermitType t = permitType.getValue();
        permitType.setHelperText(t.covers());
        permitDetail.setVisible(t.needsDetail());
        permitDetail.clear();
        if (!t.needsDetail()) return;
        List<String> options = PermitRules.detailOptions(t, data.lots());
        permitDetail.setItems(options);
        switch (t) {
            case RESIDENT, RELOCATE -> {
                permitDetail.setLabel("Zone");
                permitDetail.setItemLabelGenerator(z -> "Zone " + z);
            }
            case RESERVED -> {
                permitDetail.setLabel("Your lot letter");
                permitDetail.setItemLabelGenerator(l -> "Blue Reserved " + l);
            }
            default -> {
                permitDetail.setLabel("Your garage");
                permitDetail.setItemLabelGenerator(id -> data.lot(id).map(ParkingLot::name).orElse(id));
            }
        }
        if (!options.isEmpty()) permitDetail.setValue(options.get(0));
    }

    // Claude's assistance: class list section
    private Component classSection() {
        classList.setPadding(false);
        classList.setSpacing(false);
        Button add = new Button("Add a class", VaadinIcon.PLUS.create(), e -> addRow());
        add.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        VerticalLayout section = new VerticalLayout(sectionLabel("Your classes"), screenshotImport(), classList, add);
        section.setPadding(false);
        section.setSpacing(false);
        section.addClassName("hp-form-section");
        return section;
    }

    // Claude's assistance: adds or clears class rows
    private ClassRow addRow() {
        ClassRow row = new ClassRow();
        rows.add(row);
        classList.add(row);
        return row;
    }

    private void clearRows() {
        rows.clear();
        classList.removeAll();
    }

    // CD08 / AS07; Claude's assistance: search, example and clear buttons
    private Component findButtons() {
        Button find = findButton;
        find.addClickListener(e -> {
            if (search(true)) scrollToResults();
        });
        find.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_LARGE);
        find.setDisableOnClick(true);   // no double searches while one is running; search() turns it back on
        Button example = new Button("Try an example week", VaadinIcon.PLAY.create(), e -> loadExample());
        // "Clear my schedule" deletes the saved schedule, so it sits away from the main button, in red, and asks first
        Button forget = new Button("Clear my schedule", VaadinIcon.TRASH.create(), e -> confirmStartOver());
        forget.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_SMALL);
        forget.addClassName("hp-forget");
        HorizontalLayout buttons = new HorizontalLayout(find, example, forget);
        buttons.addClassName("hp-buttons");
        buttons.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        buttons.setWidthFull();
        buttons.setWrap(true);
        return buttons;
    }

    // Claude's assistance: scrolls to the results
    private void scrollToResults() {
        results.getElement().executeJs("const still = window.matchMedia('(prefers-reduced-motion: reduce)').matches;"
                + " this.scrollIntoView({ behavior: still ? 'auto' : 'smooth', block: 'start' });");
    }

    // Claude's assistance: ConfirmDialog asks "are you sure?" before clearing
    private void confirmStartOver() {
        ConfirmDialog dialog = new ConfirmDialog();
        dialog.setHeader("Clear your saved schedule?");
        dialog.setText("This removes your permit, classes, home address and Drive/Bus choice from this device.");
        dialog.setCancelable(true);
        dialog.setConfirmText("Clear it");
        dialog.setConfirmButtonTheme("error primary");
        dialog.addConfirmListener(e -> startOver());
        dialog.open();
    }

    // Claude's assistance: loads a sample week
    private void loadExample() {
        clearRows();
        Object[][] week = {
                {"JBHT", EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY), LocalTime.of(9, 40), LocalTime.of(10, 30)},
                {"BELL", EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), LocalTime.of(13, 0), LocalTime.of(14, 15)},
                {"ECHP", EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), LocalTime.of(11, 0), LocalTime.of(12, 15)},
                {"AFLS", EnumSet.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), LocalTime.of(14, 0), LocalTime.of(15, 15)},
        };
        for (Object[] c : week) {
            Optional<CampusBuilding> b = data.destinations().stream().filter(x -> c[0].equals(x.code())).findFirst();
            if (b.isEmpty()) continue;
            @SuppressWarnings("unchecked") EnumSet<DayOfWeek> days = (EnumSet<DayOfWeek>) c[1];
            addRow().fill(b.get(), days, (LocalTime) c[2], (LocalTime) c[3]);
        }
        if (search(false)) scrollToResults();
    }

    // Claude's assistance: clears the saved schedule
    private void startOver() {
        UI.getCurrent().getPage().executeJs("try { localStorage.removeItem($0); localStorage.removeItem($1); } catch (e) {}",
                SAVE_KEY, MODE_KEY);
        busMode = false;
        permitType.setValue(PermitType.COMMUTER);   // back to the form's starting permit; this also hides the detail box
        permitDetail.clear();
        includePay.setValue(false);
        clearRows();
        addRow();
        homeAddress.clear();
        ocrStatus.setText("");
        results.setVisible(false);
        setup.setSummaryText("Your schedule");
        setup.setOpened(true);
        UI.getCurrent().getPage().executeJs("window.scrollTo({ top: 0 })");
        Notification.show("Schedule cleared", 2500, Notification.Position.BOTTOM_START);
    }

    // ================================================================ search

    // Claude's assistance: runs the search, then re-enables the button
    private boolean search(boolean save) {
        try {
            return runSearch(save);
        } finally {
            findButton.setEnabled(true);
        }
    }

    // Claude's assistance: checks the form and shows the results
    private boolean runSearch(boolean save) {
        List<ClassMeeting> meetings = new ArrayList<>();
        ClassRow firstBad = null;
        for (ClassRow row : rows) {
            if (row.isBlank()) {
                row.clearErrors();
                continue;
            }
            if (!row.validate()) {   // marks the exact field that needs fixing
                if (firstBad == null) firstBad = row;
                continue;
            }
            row.read().ifPresent(meetings::add);
        }
        if (firstBad != null) {
            setup.setOpened(true);
            firstBad.getElement().executeJs("this.scrollIntoView({ block: 'center' })");
            warn("Fix the fields marked in red, then try again.");
            return false;
        }
        if (meetings.isEmpty()) {
            setup.setOpened(true);
            warn("Add at least one class.");
            return false;
        }
        if (permitDetail.isVisible() && permitDetail.isEmpty()) {
            String what = permitDetail.getLabel().toLowerCase(Locale.US).replaceFirst("^your ", "");
            permitDetail.setErrorMessage("Pick your " + what);
            permitDetail.setInvalid(true);
            setup.setOpened(true);
            warn("Pick your " + what + " first.");
            return false;
        }

        PermitChoice permit = new PermitChoice(permitType.getValue(), permitDetail.getValue(), includePay.getValue(), adaOnly.getValue());
        // work on new copies, and keep them only once the checks pass, so a failed search can't leave the
        // last plan half replaced on screen
        WeekPlan newPlan = recommender.recommend(permit, meetings, prefs());
        List<DayPlan> newDays = newPlan.days().stream().filter(d -> !d.suggestions().isEmpty()).toList();
        if (newDays.isEmpty()) {
            results.setVisible(false);   // the plan on screen no longer matches the form
            warn("Your permit doesn't match any lot on the campus map. Try including pay-by-the-hour lots.");
            return false;
        }
        plan = newPlan;
        classDays = newDays;
        home = null;
        if (!homeAddress.isEmpty()) {
            home = addresses.find(homeAddress.getValue()).orElse(null);
            if (home == null) {
                // not a blocker: the drive plan still shows, so a plain note, and the field stays marked for later
                homeAddress.setErrorMessage("Couldn't find that address. Check the spelling, or add the city.");
                homeAddress.setInvalid(true);
                Notification.show("Couldn't find your home address, so the bus option is off. Check it under Your schedule.", 5000,
                        Notification.Position.TOP_CENTER).addThemeVariants(NotificationVariant.LUMO_CONTRAST);
            }
        }
        if (save) save(meetings);
        // CD08
        allowedIds = recommender.allowedLots(permit).keySet().stream().map(ParkingLot::id).collect(Collectors.toSet());

        // one tab per class day in calendar order, with today marked; the card's label says "Today" / "Tomorrow"
        day = null;
        dayTabs.removeAll();
        for (DayPlan d : classDays) {
            String shortName = d.day().getDisplayName(TextStyle.SHORT, Locale.US);
            dayTabs.add(new Tab(daysFromToday(d.day()) == 0 ? shortName + " (today)" : shortName));
        }
        weekSummary();
        results.setVisible(true);
        setup.setOpened(false);
        setup.setSummaryText(String.format(Locale.US, "Edit your schedule · %d class%s · %s permit",
                meetings.size(), meetings.size() == 1 ? "" : "es", permitType.getValue().label()));

        // open on the next class day: today if you have class today, otherwise the next one
        classDays.stream().min((a, b) -> Integer.compare(daysFromToday(a.day()), daysFromToday(b.day())))
                .ifPresent(this::showDay);
        return true;
    }

    // Claude's assistance: whole-week lot summary
    private void weekSummary() {
        weekBox.removeAll();
        weekBox.setVisible(!plan.options().isEmpty());
        if (plan.options().isEmpty()) return;
        weekBox.setOpened(true);
        WeekOption one = plan.options().get(0);
        weekBox.setSummaryText("Rather park in the same lot every day? Try " + lotNames(one));
        UnorderedList list = new UnorderedList();
        list.add(new ListItem(String.format(Locale.US, "One lot all week: %s (total score %.0f)", lotNames(one), one.totalScore())));
        double best = one.totalScore();
        for (WeekOption o : plan.options().subList(1, plan.options().size())) {
            if (o.totalScore() < best - 0.5) {   // only list a bigger lot limit when it actually beats the smaller ones
                best = o.totalScore();
                list.add(new ListItem(String.format(Locale.US, "Up to %d lots: %s (%.0f%% better)", o.maxLots(),
                        o.lots().stream().map(l -> l.name() + " on " + dayLetters(o.daysFor(l))).collect(Collectors.joining("; ")),
                        100 * (one.totalScore() - o.totalScore()) / one.totalScore())));
            }
        }
        Span how = new Span("Planned with Google OR-Tools. Lower scores are better.");
        how.getStyle().set("font-size", "var(--lumo-font-size-s)").set("color", "var(--lumo-secondary-text-color)");
        weekBox.add(list, how);
    }

    // ================================================================ remembering the schedule

    // AS06; Claude's assistance: saves the schedule in the browser
    private void save(List<ClassMeeting> meetings) {
        StringBuilder sb = new StringBuilder();
        sb.append(permitType.getValue().name()).append('\t')
                .append(permitDetail.getValue() == null ? "" : permitDetail.getValue()).append('\t')
                .append(includePay.getValue()).append('\t')
                .append(homeAddress.getValue().replaceAll("[\t\n]", " ")).append('\n');
        for (ClassMeeting m : meetings) {
            sb.append(m.building().name()).append('\t')
                    .append(m.days().stream().map(d -> String.valueOf(d.getValue())).collect(Collectors.joining(","))).append('\t')
                    .append(m.start()).append('\t').append(m.end()).append('\n');
        }
        UI.getCurrent().getPage().executeJs("try { localStorage.setItem($0, $1); } catch (e) {}", SAVE_KEY, sb.toString());
    }

    // Claude's assistance: loads the saved schedule
    private void restore(String saved) {
        if (saved == null || saved.isBlank()) return;
        try {
            String[] lines = saved.split("\n");
            String[] p = lines[0].split("\t", -1);
            permitType.setValue(PermitType.valueOf(p[0]));
            if (!p[1].isEmpty() && permitDetail.isVisible()) permitDetail.setValue(p[1]);
            includePay.setValue(Boolean.parseBoolean(p[2]));
            homeAddress.setValue(p.length > 3 ? p[3] : "");
            clearRows();
            for (int i = 1; i < lines.length; i++) {
                String[] c = lines[i].split("\t");
                if (c.length < 4) continue;
                Optional<CampusBuilding> b = data.destinations().stream().filter(x -> x.name().equals(c[0])).findFirst();
                if (b.isEmpty()) continue;
                EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
                for (String d : c[1].split(",")) days.add(DayOfWeek.of(Integer.parseInt(d)));
                addRow().fill(b.get(), days, LocalTime.parse(c[2]), LocalTime.parse(c[3]));
            }
            if (rows.isEmpty()) {
                addRow();
                return;
            }
            search(false);
        } catch (RuntimeException e) {
            clearRows();
            addRow();
        }
    }

    // ================================================================ text helpers

    // CD09 / AS07; Claude's assistance: the park & ride sentence
    private static String busLine(ParkAndRide t) {
        return String.format(Locale.US, "Or park & ride: be parked at %s by %s, take %s from %s, and you're at class by %s.",
                t.lot().name(), Recommender.clock(t.beAtLot()), t.in().route(), t.in().board().name(), Recommender.clock(t.atClass()));
    }

    // Claude's assistance: "usually 85% full" or the estimated level
    private static String fullness(FillRisk.Reading r) {
        return r.observed()
                ? String.format(Locale.US, "usually %.0f%% full", r.share() * 100)
                : r.level().label().toLowerCase(Locale.US) + " (est.)";
    }

    // CD08
    private static String lotNames(WeekOption o) {
        return o.lots().stream().map(ParkingLot::name).collect(Collectors.joining(", "));
    }

    private static String dayLetters(List<DayOfWeek> days) {
        return days.stream().map(ScheduleView::letter).collect(Collectors.joining(""));
    }

    // Claude's assistance: one-letter day (R for Thursday)
    private static String letter(DayOfWeek d) {
        return d == DayOfWeek.THURSDAY ? "R" : d.getDisplayName(TextStyle.NARROW, Locale.US);
    }

    // ================================================================ one class

    // AS06 / AS07; Claude's assistance: one class row in the form
    private class ClassRow extends HorizontalLayout {
        private final ComboBox<CampusBuilding> building = new ComboBox<>("Building");
        private final CheckboxGroup<DayOfWeek> days = new CheckboxGroup<>("Days");
        private final TimePicker start = new TimePicker("Starts");
        private final TimePicker end = new TimePicker("Ends");

        ClassRow() {
            building.setItems(data.destinations());
            building.setItemLabelGenerator(CampusBuilding::name);
            building.setWidth("22em");
            building.setMaxWidth("100%");
            building.setPlaceholder("Start typing a name or code");
            days.setItems(WEEKDAYS);
            days.setItemLabelGenerator(ScheduleView::letter);
            for (TimePicker t : List.of(start, end)) {
                t.setStep(Duration.ofMinutes(5));
                t.setMin(LocalTime.of(6, 0));
                t.setMax(LocalTime.of(22, 0));
                t.setWidth("9em");
            }
            // Claude's assistance: trash button that removes this row
            Button remove = new Button(VaadinIcon.TRASH.create(), e -> {
                rows.remove(this);
                classList.remove(this);
            });
            remove.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ICON);
            remove.addClassName("hp-remove");
            remove.setAriaLabel("Remove this class");
            remove.setTooltipText("Remove this class");
            // name the class in the label, so a screen reader can tell four remove buttons apart
            // Claude's assistance: the remove button names the class for screen readers
            building.addValueChangeListener(e -> remove.setAriaLabel(e.getValue() == null
                    ? "Remove this class" : "Remove the class in " + e.getValue().name()));
            // an error clears as soon as the field is fixed
            // AS06 / AS07; Claude's assistance: clears the red error once the field is changed
            building.addValueChangeListener(e -> building.setInvalid(false));
            days.addValueChangeListener(e -> days.setInvalid(false));
            start.addValueChangeListener(e -> start.setInvalid(false));
            end.addValueChangeListener(e -> end.setInvalid(false));
            add(building, days, start, end, remove);
            addClassName("hp-class");
            setWidthFull();
            setDefaultVerticalComponentAlignment(FlexComponent.Alignment.BASELINE);
            setWrap(true);
        }

        // Claude's assistance: checks the row and marks errors
        boolean validate() {
            building.setErrorMessage("Pick a building");
            building.setInvalid(building.isEmpty());
            days.setErrorMessage("Pick at least one day");
            days.setInvalid(days.isEmpty());
            start.setErrorMessage("Add a start time");
            start.setInvalid(start.isEmpty());
            boolean endBeforeStart = !end.isEmpty() && !start.isEmpty() && !end.getValue().isAfter(start.getValue());
            end.setErrorMessage(end.isEmpty() ? "Add an end time" : "Ends before it starts");
            end.setInvalid(end.isEmpty() || endBeforeStart);
            return !(building.isInvalid() || days.isInvalid() || start.isInvalid() || end.isInvalid());
        }

        // Claude's assistance: clears the red errors
        void clearErrors() {
            building.setInvalid(false);
            days.setInvalid(false);
            start.setInvalid(false);
            end.setInvalid(false);
        }

        // Claude's assistance: fills the row from a found or saved class
        void fill(CampusBuilding b, EnumSet<DayOfWeek> d, LocalTime from, LocalTime to) {
            building.setValue(b);
            days.setValue(d);
            start.setValue(from);
            end.setValue(to);
        }

        // Claude's assistance: true if nothing was entered
        boolean isBlank() {
            return building.isEmpty() && days.isEmpty() && start.isEmpty() && end.isEmpty();
        }

        // Claude's assistance: the row as a ClassMeeting, if it's complete
        Optional<ClassMeeting> read() {
            if (building.isEmpty() || days.isEmpty() || start.isEmpty() || end.isEmpty()) return Optional.empty();
            if (!end.getValue().isAfter(start.getValue())) return Optional.empty();
            return Optional.of(new ClassMeeting(building.getValue(), days.getValue(), start.getValue(), end.getValue()));
        }
    }
}
