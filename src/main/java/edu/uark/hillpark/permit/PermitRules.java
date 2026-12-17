package edu.uark.hillpark.permit;

import edu.uark.hillpark.data.ParkingLot;

import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Claude's assistance: decides whether a permit can park in a lot
public final class PermitRules {

    // Claude's assistance: regex for zones and lot letters
    private static final Pattern RESIDENT = Pattern.compile("Resident (?:Zone |Z-?)(\\d+)");
    private static final Pattern RELOCATE = Pattern.compile("Relocate (?:Zone |Z)(\\d+)");
    private static final Pattern RESERVED = Pattern.compile("^Blue Reserved ([A-Z]{1,2})$");
    private static final List<String> PAY_TOKENS = List.of("Hourly", "Hourly Payment", "Metered", "ADA + Hourly Payment", "Hourly Parking levels 1-3");

    private PermitRules() { }

    // Claude's assistance: whether the lot is allowed by permit or by paying
    public enum Access { PERMIT, PAY }

    // Claude's assistance: record for an allowed lot: by permit or pay, and why
    public record Decision(Access access, String why) { }

    // Claude's assistance: checks if a permit can park in a lot
    public static Optional<Decision> check(ParkingLot lot, PermitChoice choice) {
        if (choice.needsAda() && !lot.hasCategory("ADA Parking")) return Optional.empty();
        Optional<Decision> byPermit = byPermit(lot, choice);
        if (byPermit.isPresent()) return byPermit;
        if ((choice.includePay() || choice.type() == PermitType.NONE) && isPay(lot)) {
            return Optional.of(new Decision(Access.PAY, lot.isGarage() ? "Pay by the hour in the garage" : "Pay by the hour"));
        }
        return Optional.empty();
    }

    // Claude's assistance: switch over permit types with each type's lot rules
    private static Optional<Decision> byPermit(ParkingLot lot, PermitChoice c) {
        List<String> t = lot.permitTokens();
        boolean economy = t.contains("Economy");
        boolean commuter = t.contains("Commuter") || t.contains("Student");
        boolean faculty = t.contains("Faculty/Staff");
        String detail = c.detail() == null ? "" : c.detail().trim();
        return switch (c.type()) {
            case COMMUTER -> commuter ? yes("Commuter permit valid")
                    : economy ? yes("Economy lot: every permit is valid") : no();
            case ECONOMY -> economy ? yes("Remote/Economy permit valid") : no();
            case FACULTY_STAFF -> faculty ? yes("Faculty/Staff permit valid")
                    : commuter ? yes("Commuter lot: Faculty/Staff permits are valid here too")
                    : economy ? yes("Economy lot: every permit is valid") : no();
            case RESERVED -> !detail.isEmpty() && t.stream().anyMatch(tok -> matches(RESERVED, tok, detail)) ? yes("Your reserved lot (" + detail + ")")
                    : faculty ? yes("Faculty/Staff lot: Reserved permits are valid here")
                    : commuter ? yes("Commuter lot: Reserved permits are valid here")
                    : economy ? yes("Economy lot: every permit is valid") : no();
            case RESIDENT -> !detail.isEmpty() && t.stream().anyMatch(tok -> matches(RESIDENT, tok, detail)) ? yes("Resident zone " + detail)
                    : economy ? yes("Economy lot: resident permits are valid here") : no();
            case RELOCATE -> !detail.isEmpty() && t.stream().anyMatch(tok -> matches(RELOCATE, tok, detail)) ? yes("Relocate zone " + detail)
                    : economy ? yes("Economy lot: every permit is valid") : no();
            case GARAGE -> lot.id().equals(detail) ? yes("Your garage")
                    : economy ? yes("Economy lot: every permit is valid") : no();
            case NONE -> no();
        };
    }

    // Claude's assistance: checks for the user's zone or lot letter
    private static boolean matches(Pattern p, String token, String detail) {
        Matcher m = p.matcher(token);
        return m.find() && m.group(1).equalsIgnoreCase(detail);
    }

    // Claude's assistance: true for garages, hourly, metered and visitor lots
    public static boolean isPay(ParkingLot lot) {
        return lot.isGarage() || lot.permitTokens().stream().anyMatch(PAY_TOKENS::contains)
                || lot.hasCategory("Visitor Parking") || "Hourly Parking".equals(lot.type());
    }

    // Claude's assistance: shortcuts for "allowed, because..." and "not allowed"
    private static Optional<Decision> yes(String why) {
        return Optional.of(new Decision(Access.PERMIT, why));
    }

    private static Optional<Decision> no() {
        return Optional.empty();
    }

    // Claude's assistance: choices for the permit detail dropdown
    public static List<String> detailOptions(PermitType type, List<ParkingLot> lots) {
        TreeSet<String> out = new TreeSet<>((a, b) -> {
            boolean na = a.chars().allMatch(Character::isDigit), nb = b.chars().allMatch(Character::isDigit);
            if (na && nb) return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
            return a.length() != b.length() ? Integer.compare(a.length(), b.length()) : a.compareTo(b);
        });
        for (ParkingLot lot : lots) {
            if (type == PermitType.GARAGE) {
                if (lot.isGarage()) out.add(lot.id());
                continue;
            }
            Pattern p = switch (type) {
                case RESIDENT -> RESIDENT;
                case RELOCATE -> RELOCATE;
                case RESERVED -> RESERVED;
                default -> null;
            };
            if (p == null) return List.of();
            for (String tok : lot.permitTokens()) {
                Matcher m = p.matcher(tok);
                if (m.find()) out.add(m.group(1));
            }
        }
        return List.copyOf(out);
    }
}
