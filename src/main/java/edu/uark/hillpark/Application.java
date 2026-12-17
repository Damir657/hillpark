package edu.uark.hillpark;

import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.server.AppShellSettings;
import com.vaadin.flow.component.page.Meta;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

// CD07 / AS06 / AS07
@SpringBootApplication
@Meta(name = "description", content = "Find the UARK parking lot that gets you closest to class.")  // Claude's assistance: page description and browser bar color for the app
@Meta(name = "theme-color", content = "#9D2235")
public class Application implements AppShellConfigurator {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }

    @Override
    public void configurePage(AppShellSettings settings) {
        // Claude's assistance: sets the tab icon to the HillPark logo
        settings.addFavIcon("icon", "images/hillpark-favicon.png", "64x64");
    }
}