package edu.uark.hillpark.map;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

// Claude's assistance: web endpoint that serves the map image
@RestController
public class BaseMapController {

    private final BaseMapSvg base;

    public BaseMapController(BaseMapSvg base) {
        this.base = base;
    }

    // Claude's assistance: returns the SVG and lets the browser cache it for a day
    @GetMapping(value = "/basemap.svg", produces = "image/svg+xml")
    public ResponseEntity<String> baseMap() {
        return ResponseEntity.ok().contentType(MediaType.valueOf("image/svg+xml"))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                .body(base.svg());
    }
}
