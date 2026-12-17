package edu.uark.hillpark.data;

import org.springframework.core.io.ClassPathResource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Claude's assistance: small CSV reader that handles commas inside quotes
public final class Csv {

    private Csv() { }

    // Claude's assistance: splits one CSV line into fields, respecting quotes
    public static List<String> split(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else quoted = !quoted;
            } else if (c == ',' && !quoted) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
    }

    // Claude's assistance: reads a CSV into rows
    public static List<Map<String, String>> read(String classpathFile) throws IOException {
        List<Map<String, String>> rows = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new ClassPathResource(classpathFile).getInputStream(), StandardCharsets.UTF_8))) {
            String headerLine = r.readLine();
            if (headerLine == null) return rows;
            if (headerLine.startsWith("﻿")) headerLine = headerLine.substring(1);
            List<String> header = split(headerLine);
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank()) continue;
                List<String> f = split(line);
                Map<String, String> row = new HashMap<>(header.size() * 2);
                for (int i = 0; i < header.size(); i++) row.put(header.get(i).trim(), i < f.size() ? f.get(i).trim() : "");
                rows.add(row);
            }
        }
        return rows;
    }
}

