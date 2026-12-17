package edu.uark.hillpark.permit;

// Claude's assistance: enum of UARK permit types
public enum PermitType {
    COMMUTER("Student commuter", "Commuter and Economy lots"),
    ECONOMY("Student remote / economy", "The Economy lot"),
    FACULTY_STAFF("Faculty/Staff", "Faculty/Staff, Commuter and Economy lots"),
    RESERVED("Blue reserved", "Your reserved lot, plus Faculty/Staff, Commuter and Economy lots"),
    RESIDENT("Resident", "Your resident zone and the Economy lot"),
    RELOCATE("Relocate", "Your relocate zone and the Economy lot"),
    GARAGE("Garage", "Your garage and the Economy lot"),
    NONE("No permit (pay to park)", "Hourly lots and garages");

    private final String label;
    private final String covers;

    PermitType(String label, String covers) {
        this.label = label;
        this.covers = covers;
    }

    public String label() {
        return label;
    }

    public String covers() {
        return covers;
    }

    // Claude's assistance: these permits also need a lot letter, zone or garage
    public boolean needsDetail() {
        return this == RESERVED || this == RESIDENT || this == RELOCATE || this == GARAGE;
    }

    // CD01
    @Override
    public String toString() {
        return label;
    }
}
