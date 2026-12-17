package edu.uark.hillpark.views;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.dom.DomEvent;
import edu.uark.hillpark.map.MapProjection;
import edu.uark.hillpark.map.OverlaySvg;

import java.util.Locale;
import java.util.function.Consumer;

// Claude's assistance: map component with zoom buttons and legend
public class CampusMap extends Div {

    // Claude's assistance: JavaScript that finds which lot was clicked
    private static final String LOT_UNDER_CLICK =
            "(event.target.closest('[data-lot]') ? event.target.closest('[data-lot]').getAttribute('data-lot') : '')";

    private final Div canvas = new Div();
    private OverlaySvg.View current;
    private OverlaySvg.View home;
    private Consumer<String> lotClick = id -> { };

    // CD07 / AS06 / AS07; Claude's assistance: puts the SVG in the page and listens for clicks on lots
    public CampusMap(MapProjection projection) {
        addClassName("hp-map");
        canvas.addClassName("hp-map-canvas");
        canvas.getElement().setProperty("innerHTML", String.format(Locale.US,
                "<svg class='hp-svg' viewBox='0 0 %.0f %.0f' preserveAspectRatio='xMidYMid meet' role='img' aria-label='Campus map'>"
                        + "<image href='basemap.svg' x='0' y='0' width='%.0f' height='%.0f'/><g class='hp-ov'></g></svg>",
                projection.width(), projection.height(), projection.width(), projection.height()));
        canvas.getElement().addEventListener("click", this::onClick).addEventData(LOT_UNDER_CLICK);

        // Claude's assistance: zoom in, zoom out and reset buttons
        Button in = tool(VaadinIcon.PLUS, "Zoom in", () -> zoomBy(0.7));
        Button out = tool(VaadinIcon.MINUS, "Zoom out", () -> zoomBy(1 / 0.7));
        Button fit = tool(VaadinIcon.CROSSHAIRS, "Back to the suggested view", () -> { if (home != null) glide(home.viewBox()); });
        Div tools = new Div(in, out, fit);
        tools.addClassName("hp-map-tools");
        add(canvas, tools, legend());
    }

    // Claude's assistance: map legend
    private static Div legend() {
        Div legend = new Div();
        legend.addClassName("hp-legend");
        legend.getElement().setAttribute("aria-hidden", "true");   // the map's own label describes the route
        legend.getElement().setProperty("innerHTML",
                "<span class='hp-key-drive'><i class='hp-sw hp-sw-pick'></i>Top picks</span>"
                        + "<span><i class='hp-sw hp-sw-ok'></i>Your permit works</span>"
                        + "<span><i class='hp-sw hp-sw-no'></i>Not for your permit</span>"
                        + "<span class='hp-key-bus'><i class='hp-sw hp-sw-line hp-sw-bus'></i>Bus</span>"
                        + "<span><i class='hp-sw hp-sw-line hp-sw-walk'></i>Walk</span>");
        return legend;
    }

    // Claude's assistance: switches the map's styling for bus mode
    public void setBusMode(boolean bus) {
        if (bus) addClassName("is-bus");
        else removeClassName("is-bus");
    }

    // Claude's assistance: draws the bus line in the route's color
    public void setBusColor(String hex) {
        if (hex != null && hex.matches("[0-9A-Fa-f]{6}")) getStyle().set("--hp-bus-line", "#" + hex);
        else getStyle().remove("--hp-bus-line");
    }

    // Claude's assistance: updates the map's description for screen readers
    public void describe(String text) {
        canvas.getElement().executeJs("this.querySelector('svg').setAttribute('aria-label', $0)", text);
    }

    // CD08 / AS07; Claude's assistance: a small icon button with a tooltip
    private Button tool(VaadinIcon icon, String label, Runnable action) {
        Button b = new Button(icon.create(), e -> action.run());
        b.addThemeVariants(ButtonVariant.LUMO_ICON, ButtonVariant.LUMO_CONTRAST, ButtonVariant.LUMO_SMALL);
        b.setAriaLabel(label);
        b.setTooltipText(label);
        return b;
    }

    // Claude's assistance: lets the page decide what a lot click does
    public void onLotClick(Consumer<String> listener) {
        this.lotClick = listener;
    }

    // Claude's assistance: reads the clicked lot's id and passes it on
    private void onClick(DomEvent e) {
        String id = e.getEventData().hasKey(LOT_UNDER_CLICK) ? e.getEventData().getString(LOT_UNDER_CLICK) : "";
        if (id != null && !id.isEmpty()) lotClick.accept(id);
    }

    // Claude's assistance: draws a new overlay and glides the map to it
    public void show(OverlaySvg.View view) {
        current = view;
        home = view;
        canvas.getElement().executeJs("const s=this.querySelector('svg'); s.querySelector('.hp-ov').innerHTML=$0; (window.hpGlide || ((svg, v) => svg.setAttribute('viewBox', v)))(s,$1);",
                view.markup(), view.viewBox());
    }

    // Claude's assistance: redraws the overlay without moving the map
    public void redraw(OverlaySvg.View view) {
        current = view;
        home = view;
        canvas.getElement().executeJs("this.querySelector('svg .hp-ov').innerHTML=$0;", view.markup());
    }

    // Claude's assistance: zooms around the center of the current view
    private void zoomBy(double factor) {
        canvas.getElement().executeJs("const s=this.querySelector('svg'); const v=s.viewBox.baseVal;"
                + "const w=v.width*$0, h=v.height*$0; (window.hpGlide || ((svg, b) => svg.setAttribute('viewBox', b)))(s,(v.x+(v.width-w)/2)+' '+(v.y+(v.height-h)/2)+' '+w+' '+h);", factor);
    }

    // Claude's assistance: smoothly moves the map to a view
    private void glide(String viewBox) {
        canvas.getElement().executeJs("(window.hpGlide || ((svg, b) => svg.setAttribute('viewBox', b)))(this.querySelector('svg'),$0);", viewBox);
    }

    // Claude's assistance: JavaScript for map pan, zoom and glide
    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        // Pan and zoom run in the browser by changing the SVG viewBox. If the server did it, every mouse move
        // would be a round trip and the map would lag. Ctrl+scroll zooms around the cursor so the spot you're
        // pointing at stays put, and the glide is skipped for people who turn on reduced motion.
        canvas.getElement().executeJs("""
                if (!window.hpGlide) {
                  window.hpGlide = (svg, target) => {
                    const to = target.split(' ').map(Number);
                    const v = svg.viewBox.baseVal;
                    const from = [v.x, v.y, v.width, v.height];
                    const still = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
                    if (still || !from[2]) { svg.setAttribute('viewBox', target); return; }
                    const t0 = performance.now(), dur = 650;
                    cancelAnimationFrame(svg._hpAnim);
                    const step = (now) => {
                      const k = Math.min(1, (now - t0) / dur), e = 1 - Math.pow(1 - k, 3);
                      svg.setAttribute('viewBox', from.map((f, i) => f + (to[i] - f) * e).join(' '));
                      if (k < 1) svg._hpAnim = requestAnimationFrame(step);
                    };
                    svg._hpAnim = requestAnimationFrame(step);
                  };
                }
                const svg = this.querySelector('svg');
                if (svg._hpWired) return;
                svg._hpWired = true;
                let drag = null;
                svg.addEventListener('pointerdown', (e) => {
                  if (e.button !== 0) return;
                  cancelAnimationFrame(svg._hpAnim);   // a drag stops a glide that is still running
                  const v = svg.viewBox.baseVal;
                  drag = { x: e.clientX, y: e.clientY, vx: v.x, vy: v.y, moved: false, scale: v.width / svg.clientWidth };
                });
                window.addEventListener('pointermove', (e) => {
                  if (!drag) return;
                  const dx = e.clientX - drag.x, dy = e.clientY - drag.y;
                  if (Math.abs(dx) + Math.abs(dy) > 4) drag.moved = true;
                  if (!drag.moved) return;
                  const v = svg.viewBox.baseVal;
                  svg.setAttribute('viewBox', (drag.vx - dx * drag.scale) + ' ' + (drag.vy - dy * drag.scale) + ' ' + v.width + ' ' + v.height);
                  svg.classList.add('is-dragging');
                });
                window.addEventListener('pointerup', () => {
                  if (drag && drag.moved) { svg._hpJustDragged = true; setTimeout(() => svg._hpJustDragged = false, 0); }
                  drag = null; svg.classList.remove('is-dragging');
                });
                svg.addEventListener('click', (e) => { if (svg._hpJustDragged) e.stopImmediatePropagation(); }, true);
                svg.addEventListener('wheel', (e) => {
                  if (!e.ctrlKey) return;
                  e.preventDefault();
                  cancelAnimationFrame(svg._hpAnim);
                  const v = svg.viewBox.baseVal, f = e.deltaY > 0 ? 1.12 : 1 / 1.12;
                  const r = svg.getBoundingClientRect();
                  const px = v.x + (e.clientX - r.left) / r.width * v.width, py = v.y + (e.clientY - r.top) / r.height * v.height;
                  svg.setAttribute('viewBox', (px - (px - v.x) * f) + ' ' + (py - (py - v.y) * f) + ' ' + v.width * f + ' ' + v.height * f);
                }, { passive: false });
                """);
        if (current != null) show(current);
    }
}
